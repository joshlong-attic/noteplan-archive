import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/// Migrates a NotePlan note archive into a folder that Obsidian can open as a vault.
///
/// Run it with the single-file source launcher (Java 21+), no build required:
///
///     java NotePlanToObsidian.java ../archive ../vault
///
/// What it does, note by note:
///   - renames `.txt` to `.md` and mirrors the folder structure
///   - rewrites `[[2026-06-18 | CS | some note]]` links, which Obsidian would otherwise read
///     as "link to `2026-06-18`, display `CS`", into real links to the migrated file
///   - turns NotePlan todos (`* thing`, `+ thing`, `* [x] thing`) into Obsidian checkboxes
///   - unpacks NotePlan calendar-event links (`![📅](...:::...:::...)`) into readable text
///   - turns `>2026-08-25` scheduling links into `[[2026-08-25]]` daily-note links
///   - adds YAML frontmatter carrying the original NotePlan title as an alias
///   - copies every attachment and asset through untouched, byte for byte
///
/// Content inside fenced code blocks is left alone.
public class NotePlanToObsidian {

    // ---------------------------------------------------------------- options

    record Options(Path source, Path target, boolean includeTrash, boolean convertTasks,
                   boolean frontmatter, boolean dateLinks, boolean events, boolean dryRun,
                   boolean force, boolean report) {
    }

    static final String USAGE = """
            Migrate a NotePlan archive into an Obsidian vault.

            usage: java NotePlanToObsidian.java <noteplan-dir> <obsidian-dir> [options]

            options:
              --skip-trash     skip the @Trash folder (default: migrate everything)
              --keep-bullets   leave '*' and '+' lines as bullets instead of checkboxes
              --no-frontmatter don't add YAML frontmatter (alias / created / source)
              --no-date-links  leave '>2026-08-25' scheduling links as plain text
              --no-events      leave NotePlan ':::' calendar-event links untouched
              --dry-run        report what would happen, write nothing
              --force          write into a non-empty target directory
              --no-report      don't write 'Migration Report.md' into the vault
              -h, --help       show this message
            """;

    // ------------------------------------------------------------- note model

    static final class Note {
        final Path source;       // absolute path of the NotePlan file
        final Path relSource;    // path relative to the NotePlan root
        final String title;      // NotePlan title (first heading, else first line, else filename)
        Path relTarget;          // path relative to the vault root, always ends in .md

        Note(Path source, Path relSource, String title) {
            this.source = source;
            this.relSource = relSource;
            this.title = title;
        }

        /// Vault-relative link target: the output path minus its `.md` extension.
        String linkTarget() {
            var s = relTarget.toString().replace('\\', '/');
            return s.substring(0, s.length() - ".md".length());
        }
    }

    static final class Stats {
        int notes, assets, skipped, tasks, checklists, links, unresolvedLinks, dailyNoteLinks,
                events, dateLinks, collisions;
        final Map<String, Integer> unresolved = new TreeMap<>();
        final List<String> warnings = new ArrayList<>();
    }

    // ----------------------------------------------------------------- driver

    public static void main(String[] args) throws IOException {
        var options = parse(args);
        if (options == null) {
            System.out.print(USAGE);
            System.exit(args.length == 0 ? 2 : 0);
            return;
        }

        var source = options.source().toAbsolutePath().normalize();
        var target = options.target().toAbsolutePath().normalize();
        if (!Files.isDirectory(source)) fail("not a directory: " + source);
        if (target.startsWith(source)) fail("the vault directory must live outside the NotePlan archive");
        if (!options.dryRun() && !options.force() && Files.isDirectory(target) && !isEmpty(target))
            fail("target directory is not empty: " + target + " (use --force to write into it anyway)");

        var stats = new Stats();
        var notes = new ArrayList<Note>();
        var assets = new ArrayList<Path>();
        scan(source, options, notes, assets, stats);

        assignTargets(notes, stats);
        var index = index(notes);

        System.out.printf("%s %,d notes and %,d assets%n  from %s%n    to %s%n%n",
                options.dryRun() ? "Would migrate" : "Migrating", notes.size(), assets.size(), source, target);

        for (var note : notes) {
            var body = transform(note, read(note.source), index, options, stats);
            write(target.resolve(note.relTarget), body, options);
            stats.notes++;
        }
        for (var asset : assets) {
            copy(asset, target.resolve(source.relativize(asset)), options);
            stats.assets++;
        }

        var report = report(options, source, target, stats, notes.size());
        if (options.report()) write(target.resolve("Migration Report.md"), report, options);
        System.out.println(report);
        if (options.dryRun()) System.out.println("(dry run: nothing was written)");
    }

    static Options parse(String[] args) {
        var positional = new ArrayList<String>();
        boolean trash = true, tasks = true, frontmatter = true, dates = true, events = true;
        boolean dryRun = false, force = false, report = true;
        for (var arg : args) {
            switch (arg) {
                case "--skip-trash" -> trash = false;
                case "--keep-bullets" -> tasks = false;
                case "--no-frontmatter" -> frontmatter = false;
                case "--no-date-links" -> dates = false;
                case "--no-events" -> events = false;
                case "--dry-run" -> dryRun = true;
                case "--force" -> force = true;
                case "--no-report" -> report = false;
                case "-h", "--help" -> {
                    return null;
                }
                default -> {
                    if (arg.startsWith("-")) fail("unknown option: " + arg);
                    positional.add(arg);
                }
            }
        }
        if (positional.size() != 2) return null;
        return new Options(Path.of(positional.get(0)), Path.of(positional.get(1)),
                trash, tasks, frontmatter, dates, events, dryRun, force, report);
    }

    // ------------------------------------------------------------------- scan

    /// Walks the archive, splitting it into notes (which get converted) and assets (which get copied).
    static void scan(Path source, Options options, List<Note> notes, List<Path> assets, Stats stats)
            throws IOException {
        Files.walkFileTree(source, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                if (dir.equals(source)) return FileVisitResult.CONTINUE;
                var name = dir.getFileName().toString();
                if (name.startsWith(".")) return FileVisitResult.SKIP_SUBTREE;
                if (!options.includeTrash() && name.equals("@Trash")) return FileVisitResult.SKIP_SUBTREE;
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                var name = file.getFileName().toString();
                if (name.startsWith(".") || !attrs.isRegularFile()) {
                    stats.skipped++;
                    return FileVisitResult.CONTINUE;
                }
                var rel = source.relativize(file);
                if (isNote(rel)) notes.add(new Note(file, rel, title(file, name)));
                else assets.add(file);
                return FileVisitResult.CONTINUE;
            }
        });
        notes.sort(Comparator.comparing(n -> n.relSource.toString()));
        assets.sort(Comparator.naturalOrder());
    }

    /// A note is a `.txt`/`.md` file that isn't sitting inside a NotePlan `*_attachments` folder,
    /// where markdown files are assets referenced by the note that owns the folder.
    static boolean isNote(Path rel) {
        var name = rel.getFileName().toString().toLowerCase(Locale.ROOT);
        if (!name.endsWith(".txt") && !name.endsWith(".md")) return false;
        for (var part : rel.getParent() == null ? Path.of("") : rel.getParent())
            if (part.toString().endsWith("_attachments")) return false;
        return true;
    }

    static final Pattern HEADING = Pattern.compile("^\\s*(#{1,6})\\s+(.*?)\\s*#*\\s*$");

    /// NotePlan keeps the real title in the note's first heading; the filename is a truncated
    /// version of it with the `|` separators flattened into double spaces.
    static String title(Path file, String filename) {
        try (var lines = Files.lines(file, StandardCharsets.UTF_8)) {
            return lines.limit(10)
                    .filter(line -> !line.isBlank())
                    .findFirst()
                    .map(line -> {
                        var m = HEADING.matcher(line);
                        return m.matches() ? m.group(2).trim() : "";
                    })
                    .filter(t -> !t.isEmpty())
                    .orElseGet(() -> stem(filename));
        } catch (IOException | UncheckedIOException e) {
            return stem(filename);
        }
    }

    static String stem(String filename) {
        var dot = filename.lastIndexOf('.');
        return dot > 0 ? filename.substring(0, dot) : filename;
    }

    // ------------------------------------------------- target paths & indexes

    /// Gives every note a unique `.md` path in the vault, keeping the folder layout and the
    /// original filename (tidied up for Obsidian) so the archive stays recognizable.
    static void assignTargets(List<Note> notes, Stats stats) {
        var taken = new HashMap<String, Note>();
        for (var note : notes) {
            var parent = note.relSource.getParent();
            var base = sanitize(stem(note.relSource.getFileName().toString()));
            var candidate = base;
            for (int n = 2; ; n++) {
                var rel = parent == null ? Path.of(candidate + ".md") : parent.resolve(candidate + ".md");
                var key = rel.toString().toLowerCase(Locale.ROOT);
                if (!taken.containsKey(key)) {
                    taken.put(key, note);
                    note.relTarget = rel;
                    break;
                }
                stats.collisions++;
                candidate = base + " (" + n + ")";
            }
        }
    }

    /// Obsidian rejects these in filenames; NotePlan is happy to use some of them in titles.
    static String sanitize(String name) {
        var s = name.replaceAll("[\\\\/:*?\"<>|\\[\\]#^]", "-")
                .replaceAll("\\s+", " ")
                .trim()
                .replaceAll("[.\\s]+$", "");
        if (s.startsWith(".")) s = "_" + s.substring(1);
        if (s.isEmpty()) s = "Untitled";
        if (s.length() > 150) s = s.substring(0, 150).trim();
        return s;
    }

    /// Links point at NotePlan *titles*, so index every note by its title and by its filename,
    /// normalized so that spacing and case differences around the `|` separators don't matter.
    static Map<String, Note> index(List<Note> notes) {
        var index = new HashMap<String, Note>();
        for (var note : notes) index.putIfAbsent(key(note.title), note);
        for (var note : notes) index.putIfAbsent(key(stem(note.relSource.getFileName().toString())), note);
        for (var note : notes) index.putIfAbsent(keyNoPipes(note.title), note);
        return index;
    }

    static String key(String s) {
        return s.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }

    static String keyNoPipes(String s) {
        return key(s).replace("|", "");
    }

    // -------------------------------------------------------------- transform

    static final Pattern FENCE = Pattern.compile("^\\s{0,3}(```|~~~)");
    static final Pattern INDENTED_HEADING = Pattern.compile("^\\s+(#{1,6}\\s)");
    static final Pattern DONE_TASK = Pattern.compile("^(\\s*)[*+]\\s+\\[([ xX>\\-])]\\s*(.*)$");
    static final Pattern OPEN_TASK = Pattern.compile("^(\\s*)([*+])\\s+(.*)$");
    static final Pattern THEMATIC_BREAK = Pattern.compile("^\\s*([*_-])(\\s*\\1){2,}\\s*$");
    static final Pattern WIKILINK = Pattern.compile("\\[\\[([^\\[\\]\\n]+)]]");
    static final Pattern EVENT = Pattern.compile("!\\[([^\\]\\n]*)]\\(([^)\\n]*:::[^)\\n]*)\\)");
    static final Pattern DATE_LINK = Pattern.compile("(?<![\\p{Alnum}>_/\\\\.,-])>(\\d{4}-\\d{2}-\\d{2})(?!\\d)");
    static final Pattern LEADING_DATE = Pattern.compile("^(\\d{4}-\\d{2}-\\d{2})");

    static String transform(Note note, String content, Map<String, Note> index, Options options, Stats stats) {
        var out = new StringBuilder();
        if (options.frontmatter() && !content.startsWith("---\n")) out.append(frontmatter(note));

        var lines = content.split("\n", -1);
        var fenced = false;
        for (int i = 0; i < lines.length; i++) {
            var line = lines[i];
            if (FENCE.matcher(line).find()) {
                fenced = !fenced;
            } else if (!fenced) {
                line = INDENTED_HEADING.matcher(line).replaceFirst("$1");
                if (options.convertTasks()) line = task(line, stats);
                if (options.events()) line = events(line, stats);
                if (options.dateLinks()) line = dateLinks(line, stats);
                line = wikilinks(line, note, index, stats);
            }
            out.append(line);
            if (i < lines.length - 1) out.append('\n');
        }
        var body = out.toString();
        return body.endsWith("\n") ? body : body + "\n";
    }

    /// Carries the NotePlan title across as an alias, so searching for it still finds the note
    /// even though the file is named after the original NotePlan filename.
    static String frontmatter(Note note) {
        var yaml = new StringBuilder("---\n");
        var alias = note.title.replaceAll("\\s+", " ").trim();
        if (!alias.isEmpty() && !alias.equalsIgnoreCase(stem(note.relTarget.getFileName().toString())))
            yaml.append("aliases:\n  - ").append(quote(alias)).append('\n');
        created(note).ifPresent(date -> yaml.append("created: ").append(date).append('\n'));
        yaml.append("noteplan-source: ").append(quote(note.relSource.toString().replace('\\', '/'))).append('\n');
        return yaml.append("---\n\n").toString();
    }

    /// NotePlan titles start with the day the note was made; fall back to the file's own timestamps.
    static Optional<LocalDate> created(Note note) {
        var m = LEADING_DATE.matcher(note.title);
        if (m.find()) {
            try {
                return Optional.of(LocalDate.parse(m.group(1)));
            } catch (RuntimeException ignored) {
                // a title like 2026-13-45; fall through to the filesystem
            }
        }
        try {
            var attrs = Files.readAttributes(note.source, BasicFileAttributes.class);
            var instant = attrs.creationTime().toInstant();
            return Optional.of(LocalDate.ofInstant(instant, ZoneId.systemDefault()));
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    static String quote(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    /// NotePlan's `*` and `+` lines are todos and checklist items, not bullets. Obsidian spells
    /// both `- [ ]`. Plain `-` lines really are bullets in NotePlan, so they're left alone.
    static String task(String line, Stats stats) {
        if (THEMATIC_BREAK.matcher(line).matches()) return line; // '* * *' is a horizontal rule
        var done = DONE_TASK.matcher(line);
        if (done.matches()) {
            stats.tasks++;
            var state = done.group(2).equals(" ") ? " " : done.group(2).toLowerCase(Locale.ROOT);
            return done.group(1) + "- [" + state + "] " + done.group(3);
        }
        var open = OPEN_TASK.matcher(line);
        if (open.matches() && !open.group(3).isBlank()) {
            if (open.group(2).equals("+")) stats.checklists++;
            else stats.tasks++;
            return open.group(1) + "- [ ] " + open.group(3);
        }
        return line;
    }

    /// `![📅](2023-10-30 06:00:::<uuid>:::NA:::lunch with Dave:::#9FC6E7)` is a NotePlan calendar
    /// event link. Obsidian renders that as a broken image, so unpack it into readable text.
    static String events(String line, Stats stats) {
        var m = EVENT.matcher(line);
        if (!m.find()) return line;
        m.reset();
        var out = new StringBuilder();
        while (m.find()) {
            var parts = m.group(2).split(":::");
            var when = parts.length > 0 ? parts[0].trim() : "";
            var what = parts.length > 3 ? decode(parts[3]).replaceFirst("^\\s*\\|\\s*", "").trim() : "";
            var icon = m.group(1).isBlank() ? "📅" : m.group(1).trim();
            var text = what.isEmpty() ? icon + " " + when : icon + " " + when + " — " + what;
            m.appendReplacement(out, Matcher.quoteReplacement(text.trim()));
            stats.events++;
        }
        return m.appendTail(out).toString();
    }

    /// Event titles arrive percent-encoded, the way NotePlan escapes them for the link body.
    static String decode(String s) {
        try {
            return java.net.URLDecoder.decode(s.replace("+", "%2B"), StandardCharsets.UTF_8);
        } catch (RuntimeException e) {
            return s;
        }
    }

    /// NotePlan schedules a task by appending `>2026-08-25`; the Obsidian equivalent is a link
    /// to that day's daily note.
    static String dateLinks(String line, Stats stats) {
        var m = DATE_LINK.matcher(line);
        if (!m.find()) return line;
        m.reset();
        var out = new StringBuilder();
        while (m.find()) {
            m.appendReplacement(out, "[[" + m.group(1) + "]]");
            stats.dateLinks++;
        }
        return m.appendTail(out).toString();
    }

    /// The important one. NotePlan titles routinely contain `|` ("2026-06-18 | CS | boot tutorial"),
    /// which Obsidian reads as its own alias separator — so `[[2026-06-18 | CS | boot tutorial]]`
    /// would silently become a link to a note called "2026-06-18". Resolve the title against the
    /// index and rewrite the link to point at the migrated file path instead.
    static String wikilinks(String line, Note from, Map<String, Note> index, Stats stats) {
        var m = WIKILINK.matcher(line);
        if (!m.find()) return line;
        m.reset();
        var out = new StringBuilder();
        while (m.find()) {
            var raw = m.group(1).trim();
            String replacement;
            if (raw.contains("{{") || raw.contains("}}")) { // template placeholder, leave it be
                replacement = m.group();
            } else {
                var display = raw.replaceAll("\\s*\\|\\s*", " - ").replaceAll("\\s+", " ").trim();
                var target = index.getOrDefault(key(raw), index.get(keyNoPipes(raw)));
                if (target == null || target == from) {
                    // A bare date is a link to that day's note, which lives in NotePlan's calendar
                    // store rather than in this archive; leave it for Obsidian's daily notes.
                    if (LEADING_DATE.matcher(raw).matches()) {
                        stats.dailyNoteLinks++;
                    } else {
                        stats.unresolvedLinks++;
                        stats.unresolved.merge(raw, 1, Integer::sum);
                    }
                    replacement = "[[" + sanitize(display) + "]]";
                } else {
                    stats.links++;
                    var path = target.linkTarget();
                    var name = path.substring(path.lastIndexOf('/') + 1);
                    replacement = name.equals(display) ? "[[" + path + "]]" : "[[" + path + "|" + display + "]]";
                }
            }
            m.appendReplacement(out, Matcher.quoteReplacement(replacement));
        }
        return m.appendTail(out).toString();
    }

    // -------------------------------------------------------------------- I/O

    static String read(Path file) throws IOException {
        return new String(Files.readAllBytes(file), StandardCharsets.UTF_8).replace("\r\n", "\n").replace("\r", "\n");
    }

    static void write(Path file, String content, Options options) throws IOException {
        if (options.dryRun()) return;
        Files.createDirectories(file.getParent());
        Files.writeString(file, content, StandardCharsets.UTF_8);
    }

    static void copy(Path from, Path to, Options options) throws IOException {
        if (options.dryRun()) return;
        Files.createDirectories(to.getParent());
        Files.copy(from, to, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
    }

    static boolean isEmpty(Path dir) throws IOException {
        try (var entries = Files.list(dir)) {
            return entries.findAny().isEmpty();
        }
    }

    static void fail(String message) {
        System.err.println("error: " + message);
        System.exit(1);
    }

    // ----------------------------------------------------------------- report

    static String report(Options options, Path source, Path target, Stats stats, int noteCount) {
        var top = new LinkedHashMap<String, Integer>();
        stats.unresolved.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .limit(25)
                .forEach(e -> top.put(e.getKey(), e.getValue()));

        var md = new StringBuilder("""
                # Migration Report

                NotePlan archive migrated to an Obsidian vault by `migration/NotePlanToObsidian.java`.

                """);
        md.append("- source: `").append(source).append("`\n");
        md.append("- vault: `").append(target).append("`\n");
        md.append("- notes converted: ").append(noteCount).append("\n");
        md.append("- assets copied: ").append(stats.assets).append("\n");
        md.append("- hidden files skipped: ").append(stats.skipped).append("\n");
        md.append("- todos converted to checkboxes: ").append(stats.tasks).append("\n");
        md.append("- checklist items converted: ").append(stats.checklists).append("\n");
        md.append("- wiki links rewritten: ").append(stats.links).append("\n");
        md.append("- wiki links left dangling: ").append(stats.unresolvedLinks).append("\n");
        md.append("- `>date` links converted to daily-note links: ").append(stats.dateLinks).append("\n");
        md.append("- links to daily notes (not part of this archive): ").append(stats.dailyNoteLinks).append("\n");
        md.append("- calendar events unpacked: ").append(stats.events).append("\n");
        md.append("- filename collisions renamed: ").append(stats.collisions).append("\n");
        if (!options.includeTrash()) md.append("- `@Trash` was skipped (`--skip-trash`)\n");

        if (!top.isEmpty()) {
            md.append("""

                    ## Links with no matching note

                    These pointed at NotePlan notes that aren't in the archive, so they became new
                    unresolved links. Obsidian shows them greyed out; creating a note with a matching
                    name reconnects them.

                    """);
            top.forEach((raw, count) -> md.append("- `[[").append(raw).append("]]`")
                    .append(count > 1 ? " (×" + count + ")" : "").append('\n'));
            if (stats.unresolved.size() > top.size())
                md.append("- ...and ").append(stats.unresolved.size() - top.size()).append(" more\n");
        }
        return md.toString();
    }
}
