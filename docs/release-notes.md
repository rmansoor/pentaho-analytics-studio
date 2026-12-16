# Studio Analysis: release notes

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
- **Save scheduled analyses again.** A schedule runs the query stored when the analysis was last saved, so it keeps the
  old rows until then. The same goes for dashboards that show saved analyses. Charts built inside a dashboard change
  by themselves.

### Show details and PDFs follow the viewer's choices

**Show details** used the saved prompt choices and skipped filters with several values, exclusions and rankings. It now
lists the rows behind the number on screen, for subtotals and totals as well. **PDF (server)** also uses the viewer's
choices. Scheduled runs have no viewer and keep the saved choices.

### Grand totals in PDFs and schedules

Ranks, running totals, and changes between the periods down the rows have no grand total, so those cells are now empty.
If the cube can't work out a total, the PDF says so and still has its rows.

### Dates relative to today move in schedules

A filter such as "last 3 months" now counts back from the day a schedule runs. Before, it kept the months of the day the
analysis was saved. This applies to scheduled analyses, alerts, and saved analyses in dashboard PDFs.

- **You don't need to save anything again.** Analyses saved earlier move too. In the rare case that the dates can't be
  found in an older file, the output says so and asks you to save it again.
- "Today" is the date in the schedule's time zone, or in the server's if the schedule has none.
- A filter with a fixed "As of" date stays on that date.
- The filter text names the periods used, for example "Month: last 3 (2026 Oct to 2026 Dec)". If the cube doesn't have
  them yet, it says that instead of only showing an empty report.
- Alerts now check the current periods, so an alert that was always or never sent may behave differently.
