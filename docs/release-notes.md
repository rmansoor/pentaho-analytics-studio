# Studio Analysis: release notes

## Helix 1.1

### CSV files of data rows only

A schedule that writes CSV has a new choice, **Plain rows only**, off at first. With it the file holds the headings and
the data rows, without subtotals, grand totals or total columns. **Export** has the same as **CSV, plain rows only**.
Existing schedules don't change.

## Helix 1.0

### Saved analyses with several filters can show different rows

Filters now apply in one fixed order: chosen members, text and dates first, then first or last N, then measure
conditions, then top or bottom N. Before, they applied in the order they were added. Rankings also use the numbers the
analysis shows.

| Analysis | Before | Now |
| --- | --- | --- |
| Top 5 customers, then only EMEA | the EMEA customers among the overall top 5, so often fewer than 5 | the top 5 customers in EMEA |
| Top 5 customers, with only 2004 across the columns | the top 5 over all years | the top 5 of 2004 |
| Sorted by sales, or with a Rank measure, with only 2004 across | the order of all years | the order of 2004 |
| Top 1 territory, or a sort by sales, in a cube where a hierarchy such as years has no All member | the top territory of each year together, or the order of the first year | the top territory, and the order, for the numbers shown |
| Two filters on different levels of a field that isn't shown, such as 2003 and January | no data | January 2003 |

Analyses with one filter, or with chosen members only, show the same rows as before, apart from the sorting and rank
change above.

**What to do**
- Open saved analyses that combine a top or bottom N, first or last N, or a measure condition with another filter, and
  check that they show what you expect.
- You don't need to save scheduled analyses again. A schedule now builds its query from the saved analysis at each run,
  so it shows the same rows as the screen. See below for the exceptions.

### Show details and PDFs follow the viewer's choices

**Show details** used the saved prompt choices and skipped filters with several values, exclusions and rankings. It now
lists the rows behind the number on screen, for subtotals and totals as well. **PDF (server)** also uses the viewer's
choices. Scheduled runs have no viewer and keep the saved choices.

### PDFs, CSV files and schedules show the table on screen

The server's PDF and CSV used to have the plain rows and a grand total. They now have the table as you see it:
subtotals, total columns, grouped headings, number formats, colors, data bars and arrows. This applies to **PDF
(server)**, schedules, and saved analyses in dashboard PDFs.

- If some totals can't be calculated, or the table can't be laid out as on screen, the PDF and the email say so. CSV
  files hold only the table.
- **Scheduled CSV files can get more lines and columns**: subtotal rows, total columns and the row's labels on every
  line, as in the CSV downloaded from the screen. Whole numbers are written as 150 instead of 150.0. If another system
  reads such a file, check it, or schedule it with **Plain rows only** (Helix 1.1).
- Long tables repeat the headings and the current group at the top of each page.
- Names in Greek, Cyrillic, Polish, Japanese, Chinese and Korean print. Before, those letters were left out.
- **Report options** has the PDF's paper (A4, Letter or A3) and orientation.

### Grand totals in PDFs and schedules

Ranks, running totals, and changes between the periods down the rows have no grand total, so those cells are now empty.
If the cube can't work out a total, the PDF says so and still has its rows.

### Schedules build their query when they run

An analysis file holds its definition (rows, columns, measures and filters) and the query made from it at the last save.
Schedules, alerts and dashboard PDFs ran that stored query. Now they build it from the definition, so fixes like the ones
above reach them without a new save.

- Analyses on a dashboard are used as they are saved now, as on screen. Before, a filtered one kept the form it had when
  the dashboard was last saved.
- If the query can't be built, the stored one runs as before, and the server log says why. That happens when the
  schedule's owner can't see one of its fields, or when the analysis is extremely large: over 100 levels on an axis, 200
  measures, 200 filters or 50,000 members in a filter.
- If the rows of that stored query can differ from the screen, the PDF and the email say so, and the owner sees a note on
  the console's **Schedules** page. To fix it, open the analysis and save it again.

### Dates relative to today move in schedules

A filter such as "last 3 months" now counts back from the day a schedule runs. Before, it kept the months of the day the
analysis was saved. This applies to scheduled analyses, alerts, and saved analyses in dashboard PDFs.

- **You don't need to save anything again.** Analyses saved earlier move too. If an older file's query
  can't be built again and its dates can't be found either, the output asks you to save it again.
- "Today" is the date in the schedule's time zone, or in the server's if the schedule has none.
- A filter with a fixed "As of" date stays on that date.
- The filter text names the periods used, for example "Month: last 3 (2026 Oct to 2026 Dec)". If the cube doesn't have
  them yet, it says that instead of only showing an empty report.
- Alerts now check the current periods, so an alert that was always or never sent may behave differently.
