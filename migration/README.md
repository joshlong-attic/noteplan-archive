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
| `* buy milk` (todo) | `- [ ] buy milk` |
| `+ buy milk` (checklist item) | `- [ ] buy milk` |
| `* [x] buy milk` | `- [x] buy milk` |
| `[[2026-06-18 \| CS \| boot tutorial]]` | `[[01 - Inbox/2026-06-18 boot tutorial\|2026-06-18 - CS - boot tutorial]]` |
| `>2026-08-25` (scheduled) | `[[2026-08-25]]` |
| `![📅](2023-10-30 06:00:::…:::lunch:::#9FC6E7)` | `📅 2023-10-30 06:00 — lunch` |
| — | YAML frontmatter: original title as an alias, created date, source path |

The wiki link rewrite is the one that matters most. NotePlan titles routinely contain `|`
("2026-06-18 | CS | boot tutorial"), and Obsidian reads `|` inside `[[…]]` as *its own* alias
separator — so an untouched NotePlan link quietly becomes a link to a note called `2026-06-18`.
The program indexes every note by title, resolves each link, and rewrites it to point at the
migrated file.

Everything else is preserved: the folder layout, filenames (minus characters Obsidian rejects),
every `_attachments` folder, and every image, PDF, and document inside them, copied byte for
byte so the relative links in the notes keep resolving. Text inside fenced code blocks is never
rewritten, so notes full of Java stay intact.

The run finishes by writing `Migration Report.md` into the vault: counts for everything it
touched, plus the list of links that pointed at notes not present in the archive.

## Options

```
--skip-trash      skip the @Trash folder (default: migrate everything)
--keep-bullets    leave '*' and '+' lines as bullets instead of checkboxes
--no-frontmatter  don't add YAML frontmatter
--no-date-links   leave '>2026-08-25' scheduling links as plain text
--no-events       leave NotePlan ':::' calendar-event links untouched
--dry-run         report what would happen, write nothing
--force           write into a non-empty target directory
--no-report       don't write 'Migration Report.md' into the vault
```

The program only ever reads the NotePlan archive, and refuses to write into a target directory
that already has files in it unless you pass `--force`.
