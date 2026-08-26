# NotePlan → Obsidian

A single-file Java program that turns a NotePlan note archive into a folder Obsidian can open
as a vault. No build tool, no dependencies — Java 21 or newer runs the source directly.

```bash
cd migration
java NotePlanToObsidian.java ../archive ../vault
```

Then in Obsidian: **Open folder as vault** → pick `vault`.

## What it changes

| NotePlan | Obsidian |
| --- | --- |
| `note.txt` | `note.md` |
| `# 2026-06-18 \| CS \| boot tutorial` (title) | filename `2026-06-18 -- CS -- boot tutorial.md` |
| `* buy milk` (todo) | `- [ ] buy milk` |
| `+ buy milk` (checklist item) | `- [ ] buy milk` |
| `* [x] buy milk` | `- [x] buy milk` |
| `[[2026-06-18 \| CS \| boot tutorial]]` | `[[01 - Inbox/2026-06-18 -- CS -- boot tutorial]]` |
| `>2026-08-25` (scheduled) | `[[2026-08-25]]` |
| `![📅](2023-10-30 06:00:::…:::lunch:::#9FC6E7)` | `📅 2023-10-30 06:00 — lunch` |
| `note_attachments/Screenshot 2025.jpg` | `assets/8f0fda7e-9cf3-31c3-9934-1c555561f0f0.jpg` |
| `# 2026-06-18 \| CS \| boot tutorial` (title heading) | removed — the filename is the title |
| — | YAML frontmatter: `title`, `created` |

## Titles

NotePlan stores a note's title as its first heading — `# 2026-06-18 | CS | boot tutorial` — and
shows it once. Obsidian titles a note by its *filename*, so that heading renders a second time at
the top of the body. The migration names the file after the title and drops the heading, leaving
the note's own headings (`## Next steps` and friends) untouched. Only the first heading goes, and
only when it still matches the note's title, so a note that opens with prose is left as it was.
Pass `--keep-title` to keep it.

That title has to survive in four places at once — the filename, the frontmatter `title`, the
alias, and the display text of every inbound link — because a note called four different things
is a note you can't search for. The `|` can't come along:

| separator | why not |
| --- | --- |
| `\|` | Obsidian's alias separator inside `[[…]]`; a file named with one is unreachable by any link |
| `:` | on Obsidian's forbidden-filename list, and illegal on Windows |
| tab | illegal on Windows (no control characters in NTFS names), and invisible |
| two spaces | normalized away by Windows, by sync tools, and by the migration's own cleanup |

So `|` becomes **` -- `**: plain ASCII, legal in a filename on every OS, absent from Obsidian's
forbidden set, and meaningless to both wiki-link and Markdown syntax. `SEPARATOR` in
`NotePlanToObsidian.java` is the single place it's defined; change it and all four follow.

The leading date is untouched, so notes still sort by date in the file explorer.

The wiki link rewrite is the one that matters most. Because the filename now *is* the title,
`[[2026-06-18 | CS | boot tutorial]]` resolves to a plain `[[01 - Inbox/2026-06-18 -- CS -- boot
tutorial]]` with no alias half — an untouched NotePlan link would instead have quietly become a
link to a note called `2026-06-18`. The program indexes every note by its title, by that title in
`--` form, and by its original filename, so links written either way resolve.

Frontmatter carries `title` — the ` -- ` form, untruncated, since filenames are capped at 150
characters and titles aren't — and `created`. Nothing in the vault preserves the original NotePlan
spelling: no pipes survive anywhere, in a filename, a link, or a property. The archive is still on
disk if a note ever needs tracing back.

## Media

NotePlan keeps a `<note name>_attachments/` folder beside every note that has one, which puts
331 folders of screenshots inline with your notes in the Obsidian sidebar. Obsidian has no
per-note attachment concept, so the migration flattens all of it into a single `assets/` folder
at the vault root, renaming each file to a UUID and rewriting every reference to match.

The UUID is derived from the file's path in the archive rather than randomly generated, so
re-running the migration produces the exact same vault instead of churning every filename.
The original filename survives as the link's alt text — `![Screenshot 2025-11-25 at 14.18.14.jpg](assets/8f0fda…jpg)` —
and `assets/asset-index.csv` records, for all 656 files, the UUID, the original NotePlan path,
and which notes reference it.

References are only rewritten when they resolve to a file that's actually in the archive, so a
URL or a typo is left exactly as it was. NotePlan wrote those references three different ways
over the years — percent-encoded, with raw spaces, and as absolute iOS sandbox paths like
`/var/mobile/Containers/…/Documents/Notes/01 - Inbox/note_attachments/x.png` — and all three
resolve. Anything still unresolved gets listed in the migration report.

To keep new attachments landing there too: **Settings → Files and links → Default location for
new attachments → In the folder specified below → `assets`**.

Everything else is preserved: the folder layout and filenames (minus characters Obsidian
rejects), and every image, PDF, and document, copied byte for byte. Text inside fenced code
blocks is never rewritten, so notes full of Java stay intact.

The run finishes by writing `Migration Report.md` into the vault: counts for everything it
touched, plus the list of links that pointed at notes not present in the archive.

## Options

```
--assets-dir X    vault folder to collect all media into (default: assets)
--skip-trash      skip the @Trash folder (default: migrate everything)
--keep-bullets    leave '*' and '+' lines as bullets instead of checkboxes
--no-frontmatter  don't add YAML frontmatter
--no-date-links   leave '>2026-08-25' scheduling links as plain text
--no-events       leave NotePlan ':::' calendar-event links untouched
--keep-title      keep the title heading in the body (Obsidian shows it twice)
--dry-run         report what would happen, write nothing
--force           write into a non-empty target directory
--no-report       don't write 'Migration Report.md' into the vault
```

The program only ever reads the NotePlan archive, and refuses to write into a target directory
that already has files in it unless you pass `--force`.
