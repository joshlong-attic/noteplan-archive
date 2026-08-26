import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URLDecoder;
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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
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
///   - collapses NotePlan's 331 per-note `*_attachments` folders into a single `assets/` folder
///     at the vault root, renaming each file to a UUID and rewriting every reference to match
///   - turns NotePlan todos (`* thing`, `+ thing`, `* [x] thing`) into Obsidian checkboxes
///   - unpacks NotePlan calendar-event links (`![📅](...:::...:::...)`) into readable text
///   - turns `>2026-08-25` scheduling links into `[[2026-08-25]]` daily-note links
///   - names each file after the note's NotePlan title, with `|` written as ` -- ` so the same
///     text is legal in a filename, a link, and a YAML property on every OS
///   - drops the note's title heading, which Obsidian would show a second time under the
///     filename it already displays as the title
///   - adds YAML frontmatter carrying that title as `title`, plus the date the note was created
///
/// Content inside fenced code blocks is left alone.
public class NotePlanToObsidian {

    // ---------------------------------------------------------------- options

    record Options(Path source, Path target, String assetsDir, boolean includeTrash,
                   boolean convertTasks, boolean frontmatter, boolean dateLinks, boolean events,
                   boolean stripTitle, boolean dryRun, boolean force, boolean report) {
    }

    static final String USAGE = """
            Migrate a NotePlan archive into an Obsidian vault.

            usage: java NotePlanToObsidian.java <noteplan-dir> <obsidian-dir> [options]

            options:
              --assets-dir X   vault folder to collect all media into (default: assets)
              --skip-trash     skip the @Trash folder (default: migrate everything)
              --keep-bullets   leave '*' and '+' lines as bullets instead of checkboxes
              --no-frontmatter don't add YAML frontmatter (alias / created / source)
              --no-date-links  leave '>2026-08-25' scheduling links as plain text
              --no-events      leave NotePlan ':::' calendar-event links untouched
              --keep-title     keep the title heading in the body (Obsidian shows it twice)
              --dry-run        report what would happen, write nothing
              --force          write into a non-empty target directory
              --no-report      don't write 'Migration Report.md' into the vault
              -h, --help       show this message
            """;

    // ------------------------------------------------------------------ model

    static final class Note {
        final Path source;       // absolute path of the NotePlan file
        final Path relSource;    // path relative to the NotePlan root
        final String title;      // NotePlan title (first heading, else filename)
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

    /// One piece of media, on its way from a per-note `*_attachments` folder to the flat
    /// `assets/` folder under a UUID name.
    static final class Asset {
        final Path source;
        final Path relSource;
        final String target;                        // e.g. assets/3f2a....jpg
        final Set<String> referencedBy = new LinkedHashSet<>();

        Asset(Path source, Path relSource, String target) {
            this.source = source;
            this.relSource = relSource;
            this.target = target;
        }
    }

    /// Everything needed to turn a link found in a note back into one of those assets.
    record AssetIndex(Path root, Map<Path, Asset> byPath, Map<String, List<Asset>> byName,
                      List<Asset> all) {
    }

    static final class Stats {
        int notes, assets, skipped, tasks, checklists, links, unresolvedLinks, dailyNoteLinks,
                events, dateLinks, collisions, mediaRefs, unresolvedMediaRefs, orphanAssets,
                titleHeadings;
        final Map<String, Integer> unresolved = new TreeMap<>();
        final Map<String, Integer> unresolvedMedia = new TreeMap<>();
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
        var media = new ArrayList<Path>();
        scan(source, options, notes, media, stats);

        assignTargets(notes, stats);
        var noteIndex = index(notes);
        var assetIndex = assets(source, media, options.assetsDir());

        System.out.printf("%s %,d notes and %,d media files%n  from %s%n    to %s%n%n",
                options.dryRun() ? "Would migrate" : "Migrating", notes.size(), media.size(), source, target);

        for (var note : notes) {
            var body = transform(note, read(note.source), noteIndex, assetIndex, options, stats);
            write(target.resolve(note.relTarget), body, options);
            stats.notes++;
        }
        for (var asset : assetIndex.all()) {
            copy(asset.source, target.resolve(asset.target), options);
            if (asset.referencedBy.isEmpty()) stats.orphanAssets++;
            stats.assets++;
        }
        write(target.resolve(options.assetsDir()).resolve("asset-index.csv"), assetIndex(assetIndex), options);

        var report = report(options, source, target, stats, notes.size());
        if (options.report()) write(target.resolve("Migration Report.md"), report, options);
        System.out.println(report);
        if (options.dryRun()) System.out.println("(dry run: nothing was written)");
    }

    static Options parse(String[] args) {
        var positional = new ArrayList<String>();
        var assetsDir = "assets";
        boolean trash = true, tasks = true, frontmatter = true, dates = true, events = true;
        boolean stripTitle = true, dryRun = false, force = false, report = true;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--assets-dir" -> {
                    if (++i == args.length) fail("--assets-dir needs a folder name");
                    assetsDir = args[i].replaceAll("^/+|/+$", "");
                    if (assetsDir.isEmpty()) fail("--assets-dir needs a folder name");
                }
                case "--skip-trash" -> trash = false;
                case "--keep-bullets" -> tasks = false;
                case "--no-frontmatter" -> frontmatter = false;
                case "--no-date-links" -> dates = false;
                case "--no-events" -> events = false;
                case "--keep-title" -> stripTitle = false;
                case "--dry-run" -> dryRun = true;
                case "--force" -> force = true;
                case "--no-report" -> report = false;
                case "-h", "--help" -> {
                    return null;
                }
                default -> {
                    if (args[i].startsWith("-")) fail("unknown option: " + args[i]);
                    positional.add(args[i]);
                }
            }
        }
        if (positional.size() != 2) return null;
        return new Options(Path.of(positional.get(0)), Path.of(positional.get(1)), assetsDir,
                trash, tasks, frontmatter, dates, events, stripTitle, dryRun, force, report);
    }

    // ------------------------------------------------------------------- scan

    /// Walks the archive, splitting it into notes (converted) and media (flattened into `assets/`).
    static void scan(Path source, Options options, List<Note> notes, List<Path> media, Stats stats)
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
                else media.add(file);
                return FileVisitResult.CONTINUE;
            }
        });
        notes.sort(Comparator.comparing(n -> n.relSource.toString()));
        media.sort(Comparator.naturalOrder());
    }

    /// A note is a `.txt`/`.md` file that isn't sitting inside a NotePlan `*_attachments` folder,
    /// where markdown files are media referenced by the note that owns the folder.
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

    static String extension(String filename) {
        var dot = filename.lastIndexOf('.');
        return dot > 0 ? filename.substring(dot).toLowerCase(Locale.ROOT) : "";
    }

    // ------------------------------------------------- target paths & indexes

    /// What NotePlan's `|` becomes. It has to survive four different places unchanged — the
    /// filename, the frontmatter `title`, the alias, and the display text of every inbound link —
    /// because a note that's called four different things is a note you can't search for.
    ///
    /// That rules out most of the obvious candidates. `|` itself is Obsidian's alias separator
    /// inside `[[…]]`, so a file named with one is unreachable by any wiki link. `:` is on
    /// Obsidian's forbidden-filename list and is illegal on Windows. A tab is illegal on Windows
    /// too (control characters aren't allowed in NTFS names) and invisible besides. Runs of spaces
    /// get normalized away by sync tools, by Windows, and by {@link #sanitize} right here.
    ///
    /// ` -- ` is plain ASCII, legal in a filename on every OS, absent from Obsidian's forbidden
    /// set, and meaningless to both wiki-link and Markdown syntax. Change this one constant and
    /// all four places follow.
    static final String SEPARATOR = " -- ";

    /// The title as it should read everywhere in the vault: NotePlan's `|` swapped for
    /// {@link #SEPARATOR}, whitespace tidied. The leading date is left exactly as it is, so notes
    /// keep sorting by date in the file explorer.
    static String display(String title) {
        return title.replaceAll("\\s*\\|\\s*", Matcher.quoteReplacement(SEPARATOR))
                .replaceAll("\\s+", " ")
                .trim();
    }

    /// Gives every note a unique `.md` path in the vault, keeping the folder layout and naming the
    /// file after the note's NotePlan title. The title is the full text; the NotePlan *filename*
    /// was a truncated copy of it with the separators flattened into double spaces.
    static void assignTargets(List<Note> notes, Stats stats) {
        var taken = new HashMap<String, Note>();
        for (var note : notes) {
            var parent = note.relSource.getParent();
            var base = sanitize(display(note.title));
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
    /// The `display` form is indexed too, so a link already written the new way — in a note you
    /// edited by hand, or on a second run over a vault — still resolves.
    static Map<String, Note> index(List<Note> notes) {
        var index = new HashMap<String, Note>();
        for (var note : notes) index.putIfAbsent(key(note.title), note);
        for (var note : notes) index.putIfAbsent(key(display(note.title)), note);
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

    /// Names every media file after a UUID derived from its path in the archive. Deriving it
    /// rather than generating a random one keeps re-runs stable: the same archive always produces
    /// the same vault, so a second run doesn't churn every filename and link.
    static AssetIndex assets(Path root, List<Path> media, String assetsDir) {
        var byPath = new LinkedHashMap<Path, Asset>();
        var byName = new HashMap<String, List<Asset>>();
        var all = new ArrayList<Asset>();
        for (var file : media) {
            var rel = root.relativize(file);
            var uuid = UUID.nameUUIDFromBytes(rel.toString().getBytes(StandardCharsets.UTF_8));
            var asset = new Asset(file, rel, assetsDir + "/" + uuid + extension(file.getFileName().toString()));
            byPath.put(file, asset);
            byName.computeIfAbsent(file.getFileName().toString().toLowerCase(Locale.ROOT),
                    k -> new ArrayList<>()).add(asset);
            all.add(asset);
        }
        return new AssetIndex(root, byPath, byName, all);
    }

    /// A plain-text record of where every UUID came from, dropped next to the media itself. CSV
    /// rather than markdown so Obsidian treats it as a file, not as another note in the vault.
    static String assetIndex(AssetIndex index) {
        var csv = new StringBuilder("asset,original_path,referenced_by\n");
        for (var asset : index.all())
            csv.append(csvCell(asset.target)).append(',')
                    .append(csvCell(asset.relSource.toString().replace('\\', '/'))).append(',')
                    .append(csvCell(String.join("; ", asset.referencedBy))).append('\n');
        return csv.toString();
    }

    static String csvCell(String s) {
        return "\"" + s.replace("\"", "\"\"") + "\"";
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
    static final Pattern MEDIA_LINK = Pattern.compile("(!?)\\[([^\\]\\n]*)]\\(([^)\\n]+)\\)");
    static final Pattern SCHEME = Pattern.compile("^[a-zA-Z][a-zA-Z0-9+.-]*:");

    static String transform(Note note, String content, Map<String, Note> notes, AssetIndex assets,
                            Options options, Stats stats) {
        var out = new StringBuilder();
        if (options.stripTitle()) content = stripTitleHeading(content, note, stats);
        if (options.frontmatter() && !hasFrontmatter(content)) out.append(frontmatter(note));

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
                line = media(line, note, assets, stats);
                if (options.dateLinks()) line = dateLinks(line, stats);
                line = wikilinks(line, note, notes, stats);
            }
            out.append(line);
            if (i < lines.length - 1) out.append('\n');
        }
        var body = out.toString();
        return body.endsWith("\n") ? body : body + "\n";
    }

    /// NotePlan keeps the title in the note's first heading and shows it once. Obsidian titles a
    /// note by its filename, so that same heading renders a second time at the top of the body.
    /// Drop it: the filename and the frontmatter alias both still carry the original text.
    static String stripTitleHeading(String content, Note note, Stats stats) {
        var lines = content.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].isBlank()) continue;
            var m = HEADING.matcher(lines[i]);
            // Only the heading the title was taken from, and only if it's still the note's title —
            // a note that opens with prose or with its own frontmatter is left exactly as it was.
            if (!m.matches() || !key(m.group(2).trim()).equals(key(note.title))) return content;
            var rest = new StringBuilder();
            for (int j = i + 1; j < lines.length; j++) {
                if (rest.isEmpty() && lines[j].isBlank()) continue; // blank lines under the heading
                rest.append(rest.isEmpty() ? "" : "\n").append(lines[j]);
            }
            stats.titleHeadings++;
            return rest.toString();
        }
        return content;
    }

    /// No spaces in the key: prose like `I just got this error:` is not a YAML mapping, and
    /// NotePlan notes are full of lines that end in a colon.
    static final Pattern YAML_KEY = Pattern.compile("^[A-Za-z_][\\w.-]*:(\\s|$)");

    /// True only for a note that already carries a real YAML block: an opening `---`, a closing
    /// one, and a `key:` line as the first thing inside.
    ///
    /// Checking for a leading `---` alone isn't enough. NotePlan notes routinely open with a `---`
    /// horizontal rule under the title, and treating that as frontmatter costs twice: the note
    /// silently gets no `title`, and Obsidian reads the rule as an opening fence and swallows the
    /// text after it looking for a close.
    static boolean hasFrontmatter(String content) {
        if (!content.startsWith("---\n")) return false;
        var end = content.indexOf("\n---", "---\n".length());
        if (end < 0) return false;
        return content.substring("---\n".length(), end).lines()
                .dropWhile(String::isBlank)
                .findFirst()
                .filter(line -> YAML_KEY.matcher(line).find())
                .isPresent();
    }

    /// Records the note's title as a property. It matches the filename character for character in
    /// the ordinary case; it differs only when {@link #sanitize} had to intervene, or when the
    /// title was long enough to be truncated to a workable filename — which is exactly when having
    /// the untruncated version on hand is worth something.
    ///
    /// Nothing here carries the original NotePlan spelling. The vault is the record now; the
    /// archive it came from is still on disk if a note ever needs tracing back.
    static String frontmatter(Note note) {
        var yaml = new StringBuilder("---\n");
        var title = display(note.title);
        if (!title.isEmpty()) yaml.append("title: ").append(quote(title)).append('\n');
        created(note).ifPresent(date -> yaml.append("created: ").append(date).append('\n'));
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
            return Optional.of(LocalDate.ofInstant(attrs.creationTime().toInstant(), ZoneId.systemDefault()));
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

    /// `![📅](2023-10-30 06:00:::<uuid>:::NA:::lunch:::#9FC6E7)` is a NotePlan calendar event
    /// link. Obsidian renders that as a broken image, so unpack it into readable text.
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

    /// Points every `![image](2022-02-05  some note_attachments/15B1CC04-….png)` at its new home
    /// in the flat assets folder. Links are only rewritten when they resolve to a file that's
    /// actually in the archive, so anything unrecognized — a URL, a typo — is left untouched.
    static String media(String line, Note note, AssetIndex index, Stats stats) {
        var m = MEDIA_LINK.matcher(line);
        if (!m.find()) return line;
        m.reset();
        var out = new StringBuilder();
        while (m.find()) {
            var raw = m.group(3).trim();
            var asset = resolve(raw, note, index);
            if (asset == null) {
                if (!SCHEME.matcher(raw).find() && raw.contains("_attachments")) {
                    stats.unresolvedMediaRefs++;
                    stats.unresolvedMedia.merge(raw, 1, Integer::sum);
                }
                m.appendReplacement(out, Matcher.quoteReplacement(m.group()));
                continue;
            }
            asset.referencedBy.add(note.relTarget.toString().replace('\\', '/'));
            stats.mediaRefs++;
            // Keep the original filename as the alt text: it's the only human-readable trace
            // left once the file itself is a UUID.
            var alt = m.group(2);
            if (alt.isBlank() || alt.equals("image") || alt.equals("file"))
                alt = asset.relSource.getFileName().toString();
            m.appendReplacement(out, Matcher.quoteReplacement(
                    m.group(1) + "[" + alt.replaceAll("[\\[\\]|]", "-") + "](" + asset.target + ")"));
        }
        return m.appendTail(out).toString();
    }

    /// NotePlan wrote these link targets several different ways over the years: percent-encoded,
    /// with raw spaces, and — for anything captured on an iPhone — as an absolute path into the
    /// app's sandbox. Try each shape before giving up.
    static Asset resolve(String raw, Note note, AssetIndex index) {
        if (raw.startsWith("http:") || raw.startsWith("https:") || raw.startsWith("mailto:")) return null;
        var here = note.source.getParent();
        for (var candidate : List.of(decode(raw), raw)) {
            var cleaned = candidate.split("[#?]")[0].trim();
            if (cleaned.isEmpty()) continue;

            var relative = lookup(here, cleaned, index);
            if (relative != null) return relative;

            // /var/mobile/Containers/…/Documents/Notes/01 - Inbox/note_attachments/x.png
            var marker = cleaned.indexOf("/Documents/Notes/");
            if (marker >= 0) {
                var fromRoot = lookup(index.root(), cleaned.substring(marker + "/Documents/Notes/".length()), index);
                if (fromRoot != null) return fromRoot;
            }

            // Last resort: the file moved, but its name is unique in the archive.
            var name = cleaned.substring(cleaned.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
            var byName = index.byName().get(name);
            if (byName != null && byName.size() == 1) return byName.getFirst();
        }
        return null;
    }

    static Asset lookup(Path base, String relative, AssetIndex index) {
        try {
            return index.byPath().get(base.resolve(relative).normalize());
        } catch (RuntimeException e) {
            return null; // an invalid path for this filesystem
        }
    }

    /// NotePlan percent-encodes link bodies; `+` is a literal plus in a path, not a space.
    static String decode(String s) {
        try {
            return URLDecoder.decode(s.replace("+", "%2B"), StandardCharsets.UTF_8);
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
                var display = display(raw);
                var target = index.getOrDefault(key(raw), index.get(keyNoPipes(raw)));
                if (target == null || target == from) {
                    // A bare date is a link to that day's note, which lives in NotePlan's calendar
                    // store rather than in this archive; leave it for Obsidian's daily notes.
                    if (LEADING_DATE.matcher(raw).matches()) {
                        stats.dailyNoteLinks++;
                    } else {
                        stats.unresolvedLinks++;
                        // Report it the way it now reads in the vault, not the way NotePlan wrote
                        // it — the report is a to-do list, and you'd search for the former.
                        stats.unresolved.merge(sanitize(display), 1, Integer::sum);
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
        var md = new StringBuilder("""
                # Migration Report

                NotePlan archive migrated to an Obsidian vault by `migration/NotePlanToObsidian.java`.

                """);
        md.append("- source: `").append(source).append("`\n");
        md.append("- vault: `").append(target).append("`\n");
        md.append("- notes converted: ").append(noteCount).append("\n");
        md.append("- media files collected into `").append(options.assetsDir()).append("/`: ")
                .append(stats.assets).append("\n");
        md.append("- media references rewritten: ").append(stats.mediaRefs).append("\n");
        md.append("- media references that resolved to nothing: ").append(stats.unresolvedMediaRefs).append("\n");
        md.append("- media files no note refers to: ").append(stats.orphanAssets).append("\n");
        md.append("- hidden files skipped: ").append(stats.skipped).append("\n");
        md.append("- duplicate title headings removed from note bodies: ")
                .append(stats.titleHeadings).append("\n");
        md.append("- todos converted to checkboxes: ").append(stats.tasks).append("\n");
        md.append("- checklist items converted: ").append(stats.checklists).append("\n");
        md.append("- wiki links rewritten: ").append(stats.links).append("\n");
        md.append("- wiki links left dangling: ").append(stats.unresolvedLinks).append("\n");
        md.append("- `>date` links converted to daily-note links: ").append(stats.dateLinks).append("\n");
        md.append("- links to daily notes (not part of this archive): ").append(stats.dailyNoteLinks).append("\n");
        md.append("- calendar events unpacked: ").append(stats.events).append("\n");
        md.append("- filename collisions renamed: ").append(stats.collisions).append("\n");
        if (!options.includeTrash()) md.append("- `@Trash` was skipped (`--skip-trash`)\n");

        md.append("\nEvery media file was renamed to a UUID; `")
                .append(options.assetsDir()).append("/asset-index.csv` records where each one came from.\n");

        section(md, "Links with no matching note", """
                These pointed at NotePlan notes that aren't in the archive, so they became new
                unresolved links. Obsidian shows them greyed out; creating a note with a matching
                name reconnects them.
                """, stats.unresolved, raw -> "`[[" + raw + "]]`");
        section(md, "Media references that resolved to nothing", """
                These pointed at attachment files that aren't in the archive. They were left exactly
                as they were, so nothing is lost if the files turn up later.
                """, stats.unresolvedMedia, raw -> "`" + raw + "`");
        return md.toString();
    }

    static void section(StringBuilder md, String heading, String blurb, Map<String, Integer> items,
                        java.util.function.Function<String, String> render) {
        if (items.isEmpty()) return;
        md.append("\n## ").append(heading).append("\n\n").append(blurb).append('\n');
        var shown = 0;
        for (var entry : items.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).limit(25).toList()) {
            md.append("- ").append(render.apply(entry.getKey()))
                    .append(entry.getValue() > 1 ? " (×" + entry.getValue() + ")" : "").append('\n');
            shown++;
        }
        if (items.size() > shown) md.append("- ...and ").append(items.size() - shown).append(" more\n");
    }
}
