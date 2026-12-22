# Studio Analysis: user guide

Studio Analysis replaces Analyzer. You build pivot tables and charts by dragging a cube's levels and measures onto a
layout, then save the result as an analysis (`.xview` file). You can open it again, put it on a dashboard,
export it, or schedule it.

The other Studio tools have their own guides:

| Tool | What it's for | Guide |
| --- | --- | --- |
| Data access | Connections and datasets, which become cubes | `data-access/docs/user-guide.md` |
| Studio Analysis | Charts and pivot tables on a cube (`.xview`) | this page |
| Studio Report | Table reports on a reporting model (`.xtable`) | `pentaho-studio-reporting/docs/user-guide.md` |
| Studio Dashboard | Dashboards built from analyses and reports (`.xboard`) | `pentaho-studio-dashboards/docs/user-guide.md` |

## Starting an analysis

There are three ways to start:
- In the Helix console (`/pentaho/console`), choose **New → Studio Analysis**.
- In the classic user console, choose **File → New → Studio Analysis**.
- Open an existing `.xview` file from **Files**.

A new analysis asks which cube to use. The cubes listed are the ones you have permission to see.

![The New menu in the Helix console](images/console-new-menu.png)

## The editor

![Editing an analysis: Sales by territory as a bar chart](images/analysis-edit.png)

The editor has three panels.

- **Fields (left)** lists the cube's measures and its dimensions with their levels. **Find a field** searches them.
  Drag a field onto the layout, or double-click it to add it where it fits best.
- **Layout (middle)** has four drop zones:
    - **Rows** (shown as **X-axis** when a chart is on screen);
    - **Columns** (**Series** on a chart);
    - **Measures**;
    - **Filters**.

  Drag fields between zones to rearrange them. Each field's menu sorts it, shows subtotals, filters it or removes it.
- **Result (right)** shows the table or chart. It updates after each change unless you turn off
  **Refresh automatically after each change** in the report options.

The toolbar runs left to right:
- new, open, save and save as;
- undo and redo (Ctrl+Z and Ctrl+Shift+Z);
- show or hide the field panels;
- table or chart, and the chart type;
- report options.

On the right are schedule, **Export**, and the **View** / **Edit** switch. View mode hides the panels so the
analysis can be read or presented.

### Charts

The chart picker has 26 views in six groups:

| Group | Types |
| --- | --- |
| Table | Pivot table |
| Bar & column | Column, stacked column, 100% stacked column, bar, stacked bar, 100% stacked bar, column-line combo, waterfall |
| Line & area | Line, area, stacked area, radar |
| Part-to-whole | Pie, donut, tree map, sunburst, funnel |
| Relationship | Scatter, bubble, heat grid, box plot |
| Other | Geo map (countries), geo map (US states), gauge, KPI tiles |

Some charts add a measure's values up: the 100% stacked charts and the waterfall. They need a plain sum or count, so
for an average, a distinct count or a ratio the chart list marks them **needs a sum or count**. An analysis saved with
one of them keeps its chart type and says why it can't be drawn.

Report options set the following:
- **Chart colors**, from palettes such as Studio, Ocean, Warm and Monochrome;
- the legend position;
- data labels;
- **small multiples**: one chart per member of a row level;
- grand totals for rows and columns;
- whether rows and columns with no data are shown;
- what empty cells show;
- the paper size and orientation of PDFs.

![A monthly trend as a line chart](images/analysis-trend.png)

### Filters

Drop a level on **Filters**, or use **Filter…** on any field, to choose how to filter:

- **Pick values**: include only, or exclude, chosen members (with search).
- **Match text**: members whose name contains, or doesn't contain, some text.
- **Top / bottom N**: for example the top 10 customers by sales.
- **First / last N**: the first or last N periods with data, for example the last 4 quarters.
- **Measure condition**: rows where a measure is above, below or between values.
- **Relative to today**: for date levels, a period counted back from today or from an **As of** date.

Filters always apply in the same order, whatever order you add them in:
1. chosen members, text and dates;
2. first or last N;
3. measure conditions;
4. top or bottom N.

A ranking uses the numbers the analysis shows. With only 2004 across the columns, the top 5 customers are the top 5 of
2004. Sorting by a measure and **Rank** use the same numbers.

### Prompts: letting viewers choose

A filter can let viewers choose its members. Open the filter's menu in **Edit** and choose **Ask viewers…**. Give it a
label, and choose whether viewers can pick several. The members you saved are where it starts.

In view mode, each prompt appears above the analysis as a searchable list.

![A Territory prompt in view mode](images/analysis-prompts.png)

- **All** shows every member. For a filter that leaves members out, viewers choose what to leave out.
- **Reset** goes back to the saved members.
- The address keeps the choices, and the link button copies it. A link such as `…/xview.view#f.territory=[Markets].[EMEA]`
  opens the analysis on EMEA.
- A Studio Dashboard can open the analysis this way when someone clicks a member (see "Linked dashboards" in the
  dashboard guide).
- A value in a link that isn't one of the prompt's members is ignored with a note.

Prompts are for convenience, not security. A viewer who chooses **All** sees everything the saved filter left out.
To keep data from some people, use roles in the cube (Mondrian security), which apply whatever the filters say.

### Measures

Beyond the cube's own measures, you can add:

- **Calculated measures**, written as a formula over other measures.
- **Derived measures**: % of total, rank, and running sum (**Add % of, rank or running sum**).
- **Trend measures**: the previous period's value, the change, the % change, or a moving average or sum over a number
  of periods.

**Name and format…** renames a measure and sets its format: number, currency, percentage, decimals, and a scale
such as thousands (K), millions (M) or billions (B). **Conditional formatting** colors cells on a scale or by rules.

**View MDX** shows the query being run, for people who know MDX.

### Totals

Subtotals (**Show subtotals** on a row level) and grand totals come from the cube, so averages, distinct counts and
ratios are right as well as sums. They cover the members the analysis shows: filter to France and Spain, and the EMEA
subtotal is for those two.

Some totals are blank because there is no right answer:
- ranks and running totals;
- a **% of** measure based on an average, a distinct count or a ratio;
- a trend measure, where the total covers the periods it compares.

A message above the table says when totals are blank because they couldn't be loaded or worked out.

### Showing the rows behind a number

Open a number's menu and choose **Show details** to list the rows it is made of, up to 500. Subtotals and totals work too.
The rows follow every filter and the choices made in the prompts. The dialog says so first when:
- a filter keeps too many members to apply to the rows. It names the filter and asks before listing them;
- the rows make a different number than the one you chose.

Averages, distinct counts and ratios aren't sums, so their rows don't add up to them.

### Exporting and printing

**Export** offers six outputs:
- **CSV**, laid out as the table on screen, with subtotals and grand totals;
- **CSV, plain rows only**: the headings and the data rows, without subtotals, grand totals or total columns. Use it to
  load the rows into another program;
- **PDF (server)**, which is laid out on the server and uses the choices made in the prompts. Its table is the one on
  screen, with subtotals, formats and colors;
- **Excel (.xlsx)**;
- **Chart image (PNG)**;
- **Print (browser)**.

## Scheduling

The schedule button runs the analysis on a timetable and saves the output (PDF or CSV) to a folder. Scheduled runs appear in
the console under **Schedules**.

A CSV file is laid out as the table on screen, with subtotals and grand totals. For a file of data rows only, choose CSV
and turn on **Plain rows only**. The choice belongs to the schedule you create; schedules made before it keep the table's
layout.

If a file says that its rows may not match the screen, open the analysis and save it again. The same note is on your
**Schedules** page until a run without the problem.

Filters relative to today count back from the day of each run, in the schedule's time zone, or the server's if it has
none. The output names the periods it used.

## What to expect

- You only see cubes, and members within them, that your permissions and the cube's security allow.
- Analyses open in Studio Dashboards as chart or table widgets, and dashboard filters apply to them there.
- Existing Analyzer reports aren't converted automatically. They keep opening in Analyzer if it is installed.
- Screenshots were taken on a Pentaho Server 11.1 test server with the SteelWheels sample cube.
