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

## Who can use it

| To… | You need |
| --- | --- |
| Open Studio Analysis and explore a cube | to be signed in, and access to the cube (see below) |
| Open a saved analysis | permission to read the file, and access to its cube |
| Save, or save as | the **Create Content** permission, and permission to write in the folder |
| Schedule an analysis | the **Schedule Content** permission (the server refuses the schedule without it) |
| Show details (the rows behind a number) | nothing extra: the same access to the cube |
| Share an analysis | permission to manage the file's permissions, in the console's **Files** |

**Access to a cube.** You see a cube when you may use its data source and, if the cube has roles, you have one of
them. Roles can also hide members, such as some territories. Everything in Studio Analysis runs as you: the cube
list, the field list, filters, totals, exports and Show details only show what your roles allow.

**Without Create Content** the editor still opens, so you can explore. **Save** and **Save as** are dimmed, and the
header shows **Explore only**. Pointing at Save says why: "You can explore here; saving needs the Create Content
permission."

![The header without Create Content: Save is dimmed and the header says Explore only](images/analysis-explore-only.png)

## Starting an analysis

There are three ways to start:
- In the Helix console (`/pentaho/console`), choose **New → Analysis**.
- In the classic user console, choose **File → New → Analysis**, or **Create New → Analysis** on Home.
- Open an existing `.xview` file from **Files**. **Open** shows it; **Edit** opens it in the editor.

![The New menu in the Helix console. This picture is older: the entry now reads Analysis](images/console-new-menu.png)

A new analysis first asks for its data, on a page called **New analysis**:

1. Search with **Search data…**, or pick from the list. It is one list: datasets that publish a cube come first, then
   the data sources (analysis models), grouped by data source. There is no Datasets / All data switch. Only data you
   may open is listed.
2. The panel on the right lists what you picked: its measures and levels.
3. Choose **Start analysis**. The editor opens with an empty layout and the title "*<data>* analysis".

![Choosing the data for a new analysis: datasets and data sources in one list](images/analysis-new.png)

A dataset that isn't published yet says "Publish it in Datasets to use it here". A dataset whose last refresh failed
says "The last refresh failed. It may show older data."

Datasets you can open but can't analyse are listed under **Can't be used here**, each with the reason:

| Reason | What it means | What to do |
| --- | --- | --- |
| "Nothing to analyse: its model has no measures." | The dataset's model has no measure, so it has no cube. | Add a measure in Datasets. |
| "Row security: an analysis would show every row. Use it in a report." | The dataset has row rules. An analysis can't apply them, so it isn't offered. | Use it in a report: its row rules apply there. |
| "Not offered for analysis." | The dataset doesn't publish a cube. | Change it in Datasets. |

If you may change the dataset, the line has **Open in Datasets**. Everyone else reads "Ask the dataset's owner".

![Can't be used here, as a user who can't change the datasets](images/analysis-cant-be-used.png)

## The editor

![Editing an analysis: Sales by territory as a table](images/analysis-table.png)

The editor has three panels:
- **Fields (left)** lists the cube's measures and its dimensions with their levels.
- **Layout (middle)** has four drop zones: **Rows**, **Columns**, **Measures** and **Filters**.
- **Result (right)** shows the table or chart. Above it, a line says how big the result is, for example
  "4 rows × 6 columns", and how long the query took.

The header runs left to right:

| Item | What it does |
| --- | --- |
| Title and path | Click the title (in Edit) to rename the analysis. A dot after it means unsaved changes. Below it is the file's path, or "Unsaved analysis". |
| **New** | Starts a new analysis, report or dashboard. |
| **Open…** | Opens a Studio file (`.xview`, `.xtable` or `.xboard`) in the editor. |
| **Save** | Saves (Ctrl+S). The first save asks where, like Save as. |
| Save as (icon) | Saves a copy under a new name or folder. |
| Undo, Redo | Undo (Ctrl+Z) and redo (Ctrl+Shift+Z) any change to the analysis. |
| Hide / show field panels | Gives the result the whole width. |
| **Table** / **Chart** | Shows the table, or opens the chart picker. The Chart button shows the chart type in use. |
| **Refresh** | Only when automatic refresh is off: runs the analysis with your changes. |
| More actions (icon) | **Report options…**, **Auto refresh**, **New calculated measure…**, **View MDX** and **Reset report**. |
| Schedule (calendar icon) | Runs the analysis on a timetable. See "Scheduling". |
| **Export** | CSV, Excel, chart image, PDF and print. See "Exporting and printing". |
| **View** / **Edit** | View hides the panels and editing tools, for reading or presenting. |

Edit is for building. In **View**, the panels, Save, undo and the layout tools are hidden, and prompts appear above the
result (see "Prompts"). The menus on members and numbers still work in View.

On a phone the header keeps only the title, the page's own buttons and View / Edit.

### An empty analysis

Until it has a measure, the result says **Build your analysis**: "Drag a measure such as Sales into Measures and a level
into Rows. You can also double-click a field to add it."

![An empty analysis](images/analysis-empty.png)

## Fields and the field list

The field list has a **Measures** group, then one group per dimension, such as Markets or Time. Click a group's name to
fold it.

- A measure (ruler icon) is a number, such as Sales.
- A level (stack icon) is a set of members, such as Territory or Years. The number beside a level is how many members
  it has.
- When a dimension has several hierarchies, each level shows its hierarchy's name after a dot.
- Fields in use are shown in bold.
- **Find a field** keeps the fields whose name, or whose dimension's name, contains the text. It ignores capitals.

To add a field:
- drag it onto a zone; or
- double-click it: a level goes to **Rows**, a measure to **Measures**; or
- use its **⋯** menu: **Add to rows**, **Add to columns** or **Filter…** for a level, **Add to measures** for a
  measure.

Levels go on Rows, Columns or Filters. Measures go in Measures. Dropping a field in the wrong zone says so ("Levels go
on rows, columns or filters" or "Measures go in the Measures zone"). A measure that is already in the analysis isn't
added twice.

## Building the pivot

### Rows, columns and measures

- **Rows** (called **X-axis (rows)** when a chart is on screen) lists the levels down the side.
- **Columns** (**Series (columns)** on a chart) lists the levels across the top.
- **Measures** lists the numbers. With several, each column level member gets one column per measure.

Each item in a zone has a menu (the arrow) and a remove button (×). Drag items to reorder them, or from one zone to
another.

A dimension's hierarchy can only be on one side: rows or columns. Moving a level to the other side takes the other
levels of the same hierarchy with it. Levels of one hierarchy always nest in their natural order, such as Years above
Quarters.

To **swap rows and columns** for a level, choose **Move to columns** or **Move to rows** in its menu, or drag it.

To remove a field, choose × or **Remove from report**. Removing a measure also removes the % of, rank, running sum and
trend measures made from it.

**Reset report** (More actions) empties rows, columns, measures and filters. Undo brings them back.

### Sorting

| Where | Choice | What it sorts |
| --- | --- | --- |
| A level's menu | **Sort A → Z**, **Sort Z → A**, **Clear sort** | That level's members by name. Without a sort, members keep the cube's order. |
| A measure's menu | **Sort high → low**, **Sort low → high**, **Clear sort** | The rows by that measure. |

Only one sort applies at a time: choosing one clears the others. With one level on rows, a measure sort orders all rows.
With several, it orders the rows within each group, so territories stay together. An arrow beside a heading shows the
sort.

A sort by a measure uses the numbers the analysis shows. With only 2004 across the columns, rows are sorted by their
2004 values.

### Hiding empty rows

By default, rows and columns with no data are hidden. To show them, turn on **Show rows and columns with no data** in
**Report options**. What empty cells show is set there too (default `-`).

### Refreshing

By default the result updates after each change. To make several changes first, turn off **Auto refresh** (More actions)
or **Refresh automatically after each change** (Report options). A **Refresh** button then runs the analysis when you are
ready. This choice is saved with the analysis.

While a change is still running, the table keeps the last complete result and the status bar shows a spinner. The rows
and the totals change together when every answer is in, so a total never shows 0 or a blank on the way.

## Menus on the table

Click a heading, or right-click a member or a number, for its menu.

| Where | How | Menu |
| --- | --- | --- |
| A row level's heading, such as Territory | click (Edit only) | the level's menu |
| A measure's heading, such as Sales | click (Edit only) | the measure's menu |
| A member, such as EMEA | right-click | **Keep only**, **Exclude**, **Keep only … and show …**, **Drill down to …** |
| A number | right-click | **Show details (drill-through)** |
| A point on a chart | click | the member's menu |

The level's menu: **Sort A → Z**, **Sort Z → A**, **Clear sort**, **Filter…**, **Top / bottom N…**, **Show subtotals**
(on row levels that have a level after them), **Also show** (other levels of the same hierarchy), **Move to columns**
or **Move to rows**, and **Remove from report**.

![A level's menu](images/analysis-level-menu.png)

The measure's menu: **Name and format…**, **Conditional formatting**, the sorts, **Filter *level* by value…** and
**Top *level* by this…** (for the innermost row level), **Add derived measure** (**% of, rank, running sum…**,
**Trend measure…**, **Calculated measure…**), **Edit formula…** (calculated measures), **Hide in chart**, and **Remove
from report**.

![A measure's menu, with Add derived measure open](images/analysis-measure-menu.png)

## Drilling

### Down

Right-click a member, such as EMEA:
- **Drill down to Country** adds the next level below it, so every territory shows its countries.
- **Keep only EMEA and show Country** filters to EMEA and adds the next level, so you see EMEA's countries only.

![A member's menu](images/analysis-member-menu.png)

**Also show** in a level's menu adds any other level of the same hierarchy, above or below.

### Up

There is no drill-up command. To go back up, remove the lower level (**Remove from report**, or × in the layout), or
use **Undo**. A **Keep only** filter stays until you remove it from the filter bar.

### Through

To see the fact rows behind a number, right-click it and choose **Show details**. See "Showing the rows behind a
number".

## Filters

Drop a level on **Filters**, or choose **Filter…** on any level, to open **Filter on *level***. It has up to six tabs.
**Apply filter** stays off until the tab is filled in.

| Tab | What it keeps | Defaults and limits |
| --- | --- | --- |
| **Pick values** | **Include only** or **Exclude** the members you tick. | The list shows the first 500 members; type in **Search values** to find others (the search ignores capitals). The line below says how many there are and how many are selected. **Clear** unticks all. |
| **Match text** | Members whose name contains the **Text**. Turn on **Exclude values that contain this text** to drop them instead. | Capitals count: "Ford" doesn't match "ford". |
| **Measure condition** | Members where a **Measure** is **greater than**, **at least**, **less than**, **at most**, **equal to**, **not equal to** or **between** values. | **Value** must be a number (and **And** for between). |
| **Top / bottom N** | The top or bottom **Count** members **By measure**. | Top, 10, the first measure. |
| **First / last N** | The first or last **Count** members that have data **With data in** a measure. Good for "the latest 3 months" that moves as data loads. | Last, 3. |
| **Relative to today** | The last *n* periods counted back from today, **including current** or **before current**. **As of (optional)** counts back from another date. | Last 3, including current, today. Only for levels with a date format in the cube; the tab says which format. |

![The filter dialog: Pick values](images/analysis-filter-values.png)

![Top / bottom N](images/analysis-filter-top.png)

![Measure condition](images/analysis-filter-measure.png)

![First / last N](images/analysis-filter-last.png)

![Relative to today](images/analysis-filter-relative.png)

Quicker ways in:
- Right-click a member: **Keep only *member*** or **Exclude *member***. This replaces any **Pick values** filter on the
  same level.
- A level's menu: **Top / bottom N…** opens on that tab.
- A measure's menu: **Filter *level* by value…** and **Top *level* by this…** filter the innermost row level by that
  measure.

### The filter bar

Each filter shows above the result in words, such as "Years is 2004" or "Top 3 Territory by Sales", and in the
**Filters** zone. Click one to change it. Choose × to remove it (Edit only). The Filters zone menu also has **Edit…**,
**Ask viewers…** (for Pick values filters) and **Remove**.

![Filters in the layout and above the result](images/analysis-filters.png)

### The order filters apply in

Filters always apply in the same order, whatever order you add them in:
1. chosen members, text and dates;
2. first or last N;
3. measure conditions;
4. top or bottom N.

A ranking uses the numbers the analysis shows. With only 2004 across the columns, the top 5 customers are the top 5 of
2004. Sorting by a measure and **Rank** use the same numbers.

### When nothing matches

The result says **No data matches these filters** and "Remove or widen a filter to see results." When a filter is
relative to today, it says instead: "A date filter is relative to today, and the cube may not have data that recent. Edit
the filter and set an "As of" date, or use "First / last N" to follow the latest data."

## Prompts: letting viewers choose

A **Pick values** filter can let viewers choose its members. In Edit, open the filter's menu in the Filters zone and
choose **Ask viewers…**.

| Field | What it does | Default and limits |
| --- | --- | --- |
| **Label** | What viewers see above the control. | The level's name; up to 60 characters. |
| **Viewers can choose several** | Off: viewers pick one member. | On, unless the saved filter has exactly one member. |

The members you saved are where the prompt starts. The dialog also shows the link names you can use. **Stop asking**
turns the prompt back into a normal filter. A prompt shows "asks viewers" on its filter in Edit, and the menu entry
reads **Ask viewers (on)…**.

![Making a filter a prompt](images/analysis-ask-viewers.png)

In View, each prompt appears above the analysis as a searchable list. Choosing members runs the analysis again.

![A Territory prompt in view mode](images/analysis-view-prompt.png)

- **All** shows every member. For a filter that leaves members out, the label ends "(leave out)", viewers choose what to
  leave out, and the empty choice is **Nothing left out**.
- The list shows the first 500 members. For more, type to search ("Showing the first 500. Type to search.").
- **Reset** goes back to the saved members. It appears once a choice differs from them.
- The address keeps the choices. The link button copies it ("Link copied, with these choices"). If the browser can't
  copy, a box shows the link to copy by hand.
- A link such as `…/xview.view#f.territory=[Markets].[EMEA]` opens the analysis on EMEA. Use the filter's id or a name
  made from its label (Product Line → `product-line`). Repeat the part for several members; leave the value empty for
  All.
- A value in a link that isn't one of the prompt's members is ignored with a note: "A value in the link didn't match
  this analysis and was ignored".
- A Studio Dashboard can open the analysis this way when someone clicks a member (see "Linked dashboards" in the
  dashboard guide).

Prompts are for convenience, not security. A viewer who chooses **All** sees everything the saved filter left out.
To keep data from some people, use roles in the cube, which apply whatever the filters say.

![An older screenshot of the prompt bar, from a test server](images/analysis-prompts.png)

## Totals and subtotals

| What | Where | Default |
| --- | --- | --- |
| Grand total row | **Report options → Grand totals for rows** | on |
| Grand total columns (one per measure, "Total") | **Report options → Grand totals for columns**; only with a level on Columns | off |
| Subtotals | **Show subtotals** in a row level's menu, on every row level except the last | off |
| Which totals a measure shows | **Name and format… → Totals to show** | **Total (from cube)** |

![Subtotals for each territory](images/analysis-subtotals.png)

**Totals to show** can add more than one total row:
- **Total (from cube)**: the cube's own total. It is right for averages, distinct counts and ratios as well as sums.
- **Sum of rows**, **Average**, **Min**, **Max**: worked out from the rows shown. Each adds a grand total row, such as
  "Grand average".

Subtotal rows and total columns show one total per measure: the cube's, or else the first one chosen.

Totals cover the members the analysis shows: filter to France and Spain, and the EMEA subtotal is for those two.

Some totals are blank because there is no right answer:
- ranks and running totals (these show no total by default);
- a **% of** measure based on an average, a distinct count or a ratio;
- a trend measure, where the total covers the periods it compares.

A message above the table says when totals are blank for another reason:

| Message | Meaning |
| --- | --- |
| "Some totals are blank: the cube can't work them out with these filters." | The combination of filters can't be totalled. |
| "Some totals are blank: the cube reported an error working them out." | The cube marked the total as an error, for example a distinct count over too many members. |
| "Some totals are blank: the result is too large." | The totals query was cut. |
| "Some totals couldn't be loaded and are blank: *error*" | The totals query failed. The error says why. |

## Measures

### Calculated measures

Choose **New calculated measure…** (More actions), or **Add derived measure → Calculated measure…** on a measure.
Change one later with **Edit formula…** in its menu.

| Field | What it does | Default |
| --- | --- | --- |
| **Name** | The column's heading. Required. | empty |
| **Formula** | An MDX number expression over measures, such as `[Measures].[Sales] / [Measures].[Quantity]`. Required. | empty |
| **Insert** | Click a measure to add its name to the formula. Lists the cube's measures and the analysis's other added measures. | |
| `+ - * / ( )` and **Clear** | Add an operator, or empty the formula. | |
| **Format** | **Default**, **Number**, **Currency** or **Percentage**. | Number |
| **Decimals** | 0 to 6. | 2 |
| **Scale** | **None**, **Thousands (K)**, **Millions (M)** or **Billions (B)**, as in **Name and format…**. | None |
| **Currency symbol** | Shown for **Currency**. | `$` |

![A new calculated measure](images/analysis-calc.png)

**Add measure** (or **Update**) checks the formula first ("Checking…"):
- Every `[Measures].[…]` name must be a measure. Otherwise the dialog says "Unknown measure: …".
- The formula is then run against the cube. If the cube refuses it, the dialog shows the cube's message, for example
  a syntax error.

The formula can use any MDX function that returns a number, such as `IIf`. For schedules and dashboards it must be
one expression: no comments, no `;`, commas only inside brackets, and none of the words SELECT, WITH, MEMBER, SET,
FROM, WHERE, DRILLTHROUGH, CREATE, UPDATE, SCOPE, CALCULATION or LookupCube.

A formula that only adds and subtracts sums and counts (`[Measures].[Sales] - [Measures].[Cost]`) adds up like them:
its totals, % of and 100% charts work. Other formulas count as ratios.

### % of, rank and running sum

**Add derived measure → % of, rank, running sum…** on a cube measure adds one of these:

| Choice | Name it gets | What it shows | Format |
| --- | --- | --- | --- |
| **% of** | % of Sales | Each row's share of the total over all rows. | percentage, 1 decimal |
| **Rank by** | Rank by Sales | 1 for the highest value across rows. | number, 0 decimals |
| **Running sum of** | Running sum of Sales | Cumulative total down the rows, in display order. | as the measure |
| **% running sum of** | % running sum of Sales | Cumulative share of the total down the rows (Pareto). | percentage, 1 decimal |

![Add % of, rank or running sum](images/analysis-derived.png)

These need a level on rows to mean anything; without one, % of shows 100%, rank 1. They are only offered on cube
measures, not on calculated ones.

### Trend measures

**Add derived measure → Trend measure…** compares each period with earlier periods of a time level on the analysis.

| Field | Choices | Default |
| --- | --- | --- |
| **Show as** | **Previous period**, **Change from previous**, **% change from previous**, **Average of previous periods**, **Sum of previous periods** | % change from previous |
| **Period level** | The time levels on rows or columns (all levels if the cube has no time dimension) | the innermost one |
| **Number of periods** | How far back. For "previous" and "change" it is the gap: 4 quarters back compares with the same quarter last year. For average and sum, how many periods. | 1 |
| **Name** | The heading | e.g. "Sales – % change from previous" |

Change and % change get green up / red down arrows. If there is no time level on the analysis, the dialog says "Add a
time level such as Years or Months to rows or columns first."

![A new trend measure](images/analysis-trend-measure.png)

### Name and format

**Name and format…** on any measure:

| Field | Choices | Default |
| --- | --- | --- |
| **Column name** | Any text, required | the measure's name |
| **Format** | **Default (from cube)**, **Number**, **Currency**, **Percentage** | Default (from cube) |
| **Decimals** | 0 to 6 | 0 |
| **Scale** | **None**, **Thousands (K)**, **Millions (M)**, **Billions (B)** | None |
| **Currency symbol** | Any text (for Currency) | $ |
| **Conditional formatting** | see below | None |
| **Totals to show** | see "Totals and subtotals" | Total (from cube) |

![Measure name and format](images/analysis-format.png)

### Conditional formatting

Set it in **Name and format…** or the measure's **Conditional formatting** menu:
- **Color scale**: green–yellow–red, red–yellow–green, blue–yellow–red or red–yellow–blue, from the lowest to the
  highest value;
- **Data bar**: red, green or blue bars in the cells;
- **Trend arrow**: green up / red down, or red up / green down, by the sign of the value.

![A data bar on Sales and a color scale on Quantity](images/analysis-conditional.png)

### Other measure choices

- **Hide in chart** keeps the measure in the table but leaves it out of charts. Handy for a sort or a filter measure.
- **View MDX** (More actions) shows the query being run, with **Copy**. It is for people who know MDX.

## Charts

Choose **Chart** to open the chart picker. It shows every type as a picture, in groups. **Table** goes back to the
pivot table.

![The chart picker](images/analysis-chart-types.png)

| Group | Type | What it draws |
| --- | --- | --- |
| Bar & column | **Column**, **Bar** | One bar per row; one series per column member or measure. |
| | **Stacked column**, **Stacked bar** | The series stacked. |
| | **100% stacked column**, **100% stacked bar** | Each series as a share of its row. Needs sums or counts. |
| | **Column-line combo** | The first series as columns, the others as lines on a second axis. |
| | **Waterfall** | The first measure's rows as rises and falls, then a **Total** bar. Needs a sum or count. |
| Line & area | **Line**, **Area**, **Stacked area** | One line per series. |
| | **Radar** | One spoke per row, one shape per series. |
| Part-to-whole | **Pie**, **Donut** | The first measure, one slice per row. |
| | **Tree map**, **Sunburst** | The first measure, nested by the row levels. |
| | **Funnel** | The first measure, largest first. |
| Relationship | **Scatter** | One point per row: first measure across, second up. |
| | **Bubble** | As scatter, with the third measure as the point's size. |
| | **Heat grid** | Rows by columns, coloured by the first measure. |
| | **Box plot** | One box per member of the first row level, from the values nested under it. |
| Other | **Geo map (countries)** | The first measure by country, from the innermost row level's names. |
| | **Geo map (US states)** | The same for US states, by name or two-letter code. |
| | **Geo map (regions of a country)** | The first measure by region (state, province…) of one country, from the innermost row level's names. When you pick it, **Report options** opens at **Region map: country**; change the country there later. Until one is chosen the chart says "Choose a country for the region map." |
| | **Geo map (points by latitude and longitude)** | One point per row: first measure latitude, second longitude, third (optional) size. |
| | **Gauge** | The first measure on a dial. |
| | **KPI tiles** | One tile per column (each measure, or each column member and measure), with its total and a small trend line of the rows. |

![Sales by territory as a column chart](images/analysis-chart.png)

![Sales by territory as a bar chart, sorted high to low](images/analysis-edit.png)

![A monthly trend as a line chart](images/analysis-trend.png)

Chart tips:
- Percentages next to other numbers on a bar, column or line chart get their own axis on the right.
- On a map, names that match no country or state are listed under it: "Not on the map: …".
- A point map with fewer than two measures says "A point map needs two measures: latitude, then longitude (a third
  sizes the points)."
- A gauge with one row shows its value. With several, it shows the largest row against the total of all rows.
- Click a point to get the member's menu: keep only, exclude, drill down.

**Charts that need sums.** The 100% stacked charts and the waterfall add a measure's values up, so they need a plain sum
or count. For an average, a distinct count or a ratio, the picker dims them and says **needs a sum or count**. An
analysis saved with one of them keeps its chart type and says why it can't be drawn, for example: "A waterfall chart adds
its bars up to a total, and Average price can't be added up. Choose another chart type, or a measure that is a plain sum
or count."

![The chart picker with an average: the 100% charts and the waterfall are dimmed](images/analysis-chart-needs-sums.png)

**Small multiples.** With two or more row levels, **Report options → Charts: small multiples by** draws one chart per
member of the level you choose. Each small chart has its own scale and no legend.

## Report options

More actions → **Report options…**. **Apply** saves the choices with the analysis.

![Report options](images/analysis-options.png)

| Option | What it does | Default |
| --- | --- | --- |
| **Show rows and columns with no data** | Shows empty rows and columns. | off |
| **Grand totals for rows** | Adds the grand total row(s). | on |
| **Grand totals for columns** | Adds a total column per measure, when a level is on Columns. | off |
| **Refresh automatically after each change** | Off shows a Refresh button. | on |
| **Empty cells show** | The text in empty cells. | `-` |
| **Chart colors** | **Studio**, **Ocean**, **Warm**, **Monochrome**, **Colour-blind safe** (Okabe–Ito colors, told apart with common colour-vision deficiencies). | Studio |
| **Chart legend** | **Top**, **Right**, **Bottom**, **Hidden**. | Top |
| **Show data labels on charts** | Values on bars, points and slices. Pie and donut slices show their share for sums and counts, else their value. | off |
| **PDF paper** | **A4**, **Letter**, **A3**. | A4 |
| **PDF orientation** | **By the table's width** (landscape from six columns), **Portrait**, **Landscape**. | By the table's width |
| **Charts: small multiples by** | One chart per member of a row level. Only with two or more row levels. | None (single chart) |

## Showing the rows behind a number

Right-click a number and choose **Show details (drill-through)** to list the fact rows it is made of.

![The cell menu](images/analysis-cell-menu.png)

![Details: the rows behind Sales for EMEA](images/analysis-details.png)

- It works for ordinary cells, subtotals, grand totals and total columns. A total with no value has no menu.
- It works for the cube's own (stored) measures only. For calculated, derived and trend measures the menu reads
  "Details are only available for stored measures".
- The rows follow every filter and the viewer's prompt choices.
- The dialog shows up to 500 rows ("500 rows (first 500 shown)" when there are more). **Download CSV** saves the rows
  shown as `details.csv`.
- Anyone who can see the analysis can use it. Your role decides which rows you get.

The dialog explains when the rows aren't simply the number:

| Message | Meaning and what to do |
| --- | --- |
| "This filter keeps too many members to apply to the rows: *filter*. Without it the list includes rows that aren't part of this number." | A Top N, last N or measure filter keeps more than 1,000 members. Choose **Show rows without this filter**, or narrow the filter. |
| "This number is the *sum of the rows shown*, worked out on the screen. The rows below are the ones behind those rows; together they make *x*, not *y*." | You clicked a Sum, Average, Min or Max total. |
| "These rows make *x*, not the *y* you clicked, so they may not be the ones behind it. Refresh the analysis and try again." | The data changed since the analysis ran. |
| "Only the rows your role may see are listed, so they don't add up to the number." | Your role sees part of the data. |
| "this number isn't a sum, so the rows don't add up to it" (beside the row count) | Averages, distinct counts and ratios. |
| "The filters leave no rows behind this number." | Nothing to list. |
| "Details aren't available …" or "Too many rows to list with your role. Choose a smaller number, for example one country" | Your role limits what can be listed. Pick a smaller cell. |
| "Drill-through is not available for this value" | The cube can't list rows for this number. Ask the cube's owner. |

## Exporting and printing

**Export** offers six outputs. All of them use what is on screen: the fields last run, with the viewer's prompt choices.

![The Export menu](images/analysis-export.png)

| Output | What you get | Limits |
| --- | --- | --- |
| **CSV** | The table as on screen, with subtotals and grand totals, as `<title>.csv`. Numbers are plain, without formats. | Made in the browser. |
| **CSV, plain rows only** | The headings and the data rows, without subtotals, grand totals or total columns. Use it to load the rows into another program. | Made in the browser. |
| **Excel (.xlsx)** | The table with number formats, including the scale (K, M, B): cells keep the full number, and Excel shows it scaled. Headings are shaded and totals bold. Color scales keep their cell colors, arrows color the number green or red, and text colors from the cube's formats are kept. | Data bars aren't kept. The colors are fixed, so they don't change if you edit numbers in Excel. |
| **Chart image (PNG)** | The chart as a picture. | Off for the table, KPI tiles and small multiples. |
| **PDF (server)** | Made on the server: the title, the filters in words, the chart (for chart types), and the table as on screen with subtotals, formats and colors. Paper and orientation come from Report options. | No chart picture for KPI tiles or small multiples. |
| **Print (browser)** | Opens a print page with the title and the table (or the chart) and starts printing. | Needs pop-ups: otherwise "Allow pop-ups to print". |

A PDF can carry a note at the top:
- "Some totals could not be calculated, so they are missing here."
- "This table shows only plain rows, because it could not be laid out as on the screen. Subtotals and formatting may be
  missing."

Japanese, Chinese and Korean text in PDFs uses the reader's own fonts. Arabic, Hebrew and Indic scripts aren't
supported in PDFs.

## Saving, opening and sharing

### Save and Save as

1. Choose **Save** (or Ctrl+S). A new analysis asks where, like **Save as**.
2. In **Save analysis as**, pick a folder on the left (**Home** is your home folder) and type a **File name**. `.xview`
   is added for you.
3. Choose **Save**. A note says "Saved *name*".

![Save analysis as](images/analysis-save-as.png)

- A name can't contain `\ / : * ? " < > |`.
- If the file exists, the dialog asks "Replace "*name*"?" first.
- On the first save, a title that is still the one made for you (such as "SteelWheelsSales analysis") becomes the file
  name.
- The file keeps the layout, filters, measures, formats, options and the query, so schedules and the server's PDF can
  run it without a browser.
- Studio Analysis keeps no versions of its own: saving replaces the file. Use **Save as** to keep a copy.
- Leaving the page with unsaved changes makes the browser ask first. The tab's title starts with • while there are
  unsaved changes.

### Open

**Open…** lists folders and Studio files. Picking an analysis opens it in Edit. Picking a report or dashboard opens it
in its own tool.

### Share

An analysis is a file in the repository, so you share it the way you share any file:
1. Save it in a folder the other people can read, such as a shared folder under Public.
2. Set its permissions in the console's **Files**, if needed.
3. Send the link. A link ending `xview.view` opens in View; `xview.edit` opens in Edit.

The other people also need access to the cube. They see only what their roles allow, which can differ from what you see.
With prompts, a link can carry the viewer's choices (see "Prompts").

`.xview` files can be downloaded and uploaded with the console's file tools like other content.

## Scheduling

The schedule button (calendar icon) runs the saved analysis on a timetable and saves the output to a folder. Scheduled
runs appear in the console under **Schedules**.

![The Schedule dialog](images/analysis-schedule.png)

| Field | What it does | Default |
| --- | --- | --- |
| **Schedule name** | The schedule's name and the output file's name. Can't contain `\ / : * ? " < > |`. | the analysis's title |
| **Repeat** | **Once**, **Daily**, **Weekly**, **Monthly** | Weekly |
| **Starting** (or **Date** for Once), **Time** | When it first runs, in your browser's time. | today, 07:00 |
| **Days of the week** | For Weekly. | Mon |
| **Day of month** | For Monthly: 1 to 31. | 1 |
| **Save output to folder** | A repository folder, starting with `/`. | your home folder |
| **Format** | **PDF** or **CSV**. | PDF |
| **Plain rows only** | For CSV: headings and data rows only. | off |
| **Values for this schedule** | One picker per Pick values filter, starting with the saved members. **Reset to saved** puts them back. | the saved members |
| **Only deliver when a condition is met (alert)** | Each run checks the data first. **Check** **Any row**, **Every row**, the **Grand total** or the **Number of rows**, **Of** a measure, **Is** a comparison, **Value** a number. | off |
| **Also email the result** | **To** (several addresses with commas), **Subject**, **Message**. Uses the server's mail settings. | off |

The analysis must be saved first: schedules run the saved version. With unsaved changes the dialog says "Save the file
first: schedules run the saved version." The **Format** belongs to the schedule you create; choosing it doesn't change
the analysis. It starts on the format saved with the analysis.

A CSV file is laid out as the table on screen, with subtotals and grand totals. For a file of data rows only, choose CSV
and turn on **Plain rows only**. The choice belongs to the schedule you create; schedules made before it keep the table's
layout.

Filters relative to today count back from the day of each run, in the schedule's time zone, or the server's if it has
none. The output names the periods it used.

A schedule builds its query from the saved analysis at each run. If it can't, it runs the query stored in the file,
and the output says: "These rows may not match the screen, because this analysis was last saved by an older version. To
fix it, open the analysis and save it again." The same note is on your **Schedules** page until a run without the
problem.

## Behind the scenes

- **Where it runs.** Each change runs a query on the cube as you. Totals are a few small extra queries. Nothing runs in
  the browser except the layout, the charts and the CSV and Excel files.
- **Reuse.** The same query within a minute uses the answer it already has. The field list is kept for 10 minutes;
  reload the page to see new fields sooner. The cube itself also keeps results; ask an administrator if data looks old.
- **Size.** A result can have up to 250,000 cells (rows times columns). A bigger one stops with "Result too large (*n*
  cells). Add filters or reduce the number of levels."
- **Time.** A slow query is stopped by the cube's time limit (see "For administrators"). Right after the server starts,
  a query that fails because the cube is still loading is tried again.
- **Language.** The tool follows the language chosen in the console: English, German, Spanish, French or Chinese
  (Simplified). Names of cubes, levels and members come from the cube.

## Messages and what to do

### Opening and saving

| Message | Meaning | What to do |
| --- | --- | --- |
| "File not found: *path*" | The file was moved or deleted. | Open it again from Files. |
| "You don't have access to *path*" | You may not read the file. | Ask its owner to share it. |
| "Could not open *path*" / "*path* is not a valid Studio file" / "*path* is not a Studio analysis" | The file is damaged, or of another kind. | Open it with its own tool, or ask its owner. |
| "This data can't be opened. Its data model "*name*" doesn't exist, or you don't have access to it. An administrator can give you access." | The cube is gone, or your roles don't allow it. | Ask an administrator. |
| "You can't save in *folder*. Choose a folder you can change, such as your home folder." | No write permission there. | Pick another folder. |
| "Saving needs the Create Content permission, which you don't have" / **Explore only** | No Create Content. | Ask an administrator, or explore without saving. |
| "The document is empty or too large to save" | Over 20 MB. | Remove fields or filter members. |
| "The server cannot store Studio files yet: …" | The server isn't ready for `.xview` files. | Try again in a minute; if it stays, tell an administrator. |
| "Saving failed (*status*)" / "Not saved: *reason*" | The server refused the save. | Read the reason; try Save as. |
| **Your session has ended** | You were signed out. | **Sign in (new tab)**, then carry on: unsaved changes stay on the page until you leave it. |

### Building and running

| Message | Meaning | What to do |
| --- | --- | --- |
| "Levels go on rows, columns or filters" / "Measures go in the Measures zone" | A field was dropped in the wrong zone. | Drop it in the right one. |
| "Add at least one measure" | The analysis has no measure. | Add one. |
| "Filter value must be a number" | A measure condition has text. | Type a number. |
| 'Calculated measure "*name*" has no formula' / 'Trend measure "*name*" is not configured' | A measure in the file is incomplete. | Edit or remove it. |
| "Unknown measure: …" | A formula names a measure the cube doesn't have. | Use **Insert** to add names. |
| "Result too large (*n* cells). Add filters or reduce the number of levels." | Over 250,000 cells. | Filter, or move a level to Filters. |
| "This view combines too many values (about *n*). Add a filter or move a field to Filters." with the fields on rows and columns | The fields on rows or columns make more combinations than the server computes (its Mondrian result limit, often 5,000,000). The layout stays as it was. | Add a filter, move a field to Filters, or turn off **Show empty rows**. Four or more fields on rows usually run when empty rows are hidden. |
| **Something went wrong** with details | The cube refused the query. | Read the details; undo the last change. |
| **No data matches these filters** | Nothing left after the filters. | Widen or remove a filter. |
| "A value in the link didn't match this analysis and was ignored" | A link named a member the prompt doesn't have. | Check the link. |
| Totals messages | See "Totals and subtotals". | |
| Chart messages | See "Charts". | |

### Exports and schedules

| Message | Meaning | What to do |
| --- | --- | --- |
| "Export failed (*status*)" or the server's reason | The PDF couldn't be made. | Try again; check the reason. |
| "This analysis has no saved query yet. Open it in Analytics Studio and save it once." | The file was never saved from the editor. | Open and save it. |
| "*Label* takes one value" / "A value chosen for *label* isn't available" / "This analysis doesn't ask viewers for one of the filters that were sent" | The prompt choices sent with a PDF don't fit the analysis. | Reload the analysis and export again. |
| "Chart image too large" | The chart picture is over 12 MB. | Make the window smaller, or export the table. |
| "Allow pop-ups to print" | The browser blocked the print page. | Allow pop-ups for the server. |
| "Save the file first: schedules run the saved version." | Unsaved changes. | Save, then schedule. |
| "Give the schedule a name." / "The name cannot contain …" / "Choose a start date and time." / "Pick at least one day of the week." / "Day of month must be 1–31." / "Choose an output folder." / "Enter one or more valid email addresses." / "Pick at least one value for *label*." / "Choose what the alert checks." / "The alert threshold must be a number." | The form isn't complete. | Fix the field named. |
| "Scheduling failed (*status*)" | The server refused the schedule, for example without Schedule Content. | Ask an administrator. |
| "Scheduled "*name*". Output goes to *folder*." | Done. | Manage it on **Schedules**. |

## For administrators

### Settings file

Studio Analysis has one settings file: `pentaho-solutions/system/analytics-studio/settings.xml`. It ships with the
plugin, with each setting at its default; on an older install that lacks it, create it. Its settings limit the charts drawn into **scheduled** PDFs, which the
server draws itself. A chart that isn't drawn shows as its table, and the server log says why.

| Setting | What it does | Default |
| --- | --- | --- |
| `pdf-chart-engines` | Charts drawn at once (each takes about 25 MB while it draws). | 2 |
| `pdf-chart-wait-seconds` | How long a PDF waits for a free engine before it shows the table instead. | 10 |
| `pdf-chart-timeout-seconds` | A chart taking longer is stopped and shown as its table. | 10 |
| `pdf-chart-max-instructions` | The same, counted in script instructions. | 2000000000 |
| `pdf-chart-max-cells` | Charts of more cells (rows times series) show as their table. | 50000 |

```xml
<?xml version="1.0" encoding="UTF-8"?>
<settings>
  <pdf-chart-engines>2</pdf-chart-engines>
  <pdf-chart-max-cells>50000</pdf-chart-max-cells>
</settings>
```

The settings are read when the first scheduled chart is drawn, so restart the server after changing them. PDFs exported
from the screen use the browser's own chart picture and aren't affected.

### Settings elsewhere that change Studio Analysis

| What | Where | Default |
| --- | --- | --- |
| Query time limit | `mondrian.rolap.queryTimeout` in `pentaho-solutions/system/mondrian/mondrian.properties` (seconds) | 300 |
| Largest result the cube builds | `mondrian.result.limit` in the same file | 5000000 |
| **Relative to today** filters | The level's `AnalyzerDateFormat` annotation in the cube's schema, as for Analyzer, for example `[yyyy].['QTR'q].[MMM]` | none: the tab is hidden |
| Trend measures' period levels | A dimension of type `TimeDimension` in the schema | none: every level on the analysis is offered |
| Who sees which cubes and members | Roles in the cube's schema, and the data source's permissions | |
| Save | The **Create Content** permission, given to roles | |
| Schedule | The **Schedule Content** permission | |
| Email from schedules | The server's mail settings | |

### Fixed limits

These are built in and can't be changed:

| Limit | Value |
| --- | --- |
| Cells in one result | 250,000 |
| Members listed in a filter or prompt list | 500 at first; search to find others (the server gives at most 5,000 per request) |
| Rows in Show details | 500 |
| Members a value-based filter may write out for Show details | 1,000 |
| Members a role may name in one Show details query | 2,000 |
| Size of an `.xview` file | 20 MB |
| Chart picture sent with a PDF export | 12 MB |
| Prompt label | 60 characters |
| A saved analysis run by a schedule | up to 100 levels per side, 200 measures, 200 filters, 50,000 members in a filter, 20,000 characters in a formula; counts in filters from 1 to 100,000 |

### Checking the plugin

`GET /pentaho/plugin/analytics-studio/api/system/status` answers with the plugin's version and whether `.xview` files
can be stored (`extensionsReady`). The editor calls it before every save and repairs the registration when it can.

## Tips

- Turn off **Auto refresh** before building a large analysis, then choose **Refresh** once.
- Use **First / last N** rather than fixed members for "the latest months", so the analysis rolls forward by itself.
- Put a level you only filter on in **Filters**, not on Rows: the result stays small.
- To compare with the same period last year, add a **Trend measure** on Quarters with **Number of periods** 4 (or on
  Months with 12).
- **Hide in chart** keeps a helper measure out of the chart.
- Before sharing, switch to **View** to check what viewers see, and copy the link from there.
- Save a copy with **Save as** before big changes: there are no versions.

## Known limits

- Maps know countries (Natural Earth 1:110m), US states and the regions of one country at a time (Natural Earth
  admin-1). There are no cities.
- Small multiples: each chart has its own scale; there is no shared scale.
- **Relative to today** needs the `AnalyzerDateFormat` annotation. Without it, use **First / last N**.
- There is no drill-up command; remove the lower level instead.
- The Excel file doesn't keep data bars, and its conditional colors are fixed: they don't change if you edit numbers in Excel.
- Analyzer reports aren't converted. They keep opening in Analyzer if it is installed.
- There is no "apply calculated measure to the data source": a calculated measure belongs to the analysis.
- PDFs don't support Arabic, Hebrew or Indic scripts.

## Troubleshooting and FAQ

**The cube I need isn't in the list.** You don't have access to its data source, or none of its roles. Ask an
administrator. A dataset must be published before it is listed.

**The numbers differ from a colleague's.** Roles can hide members, so two people can see different totals for the same
analysis.

**Why is a total blank?** Ranks and running sums have no total. Nor do % of an average or a ratio, or trends over
totalled periods. Otherwise read the message above the table.

**The Relative to today tab is missing.** The level has no date format in the cube. Use First / last N, or ask the
cube's owner to add the `AnalyzerDateFormat` annotation.

**My last-3-months filter shows nothing.** The cube has no data that recent. Set an **As of** date, or use **First /
last N**.

**Show details is dimmed.** It works for the cube's own measures only, not calculated, derived or trend measures.

**Show details lists rows that don't add up.** Averages, distinct counts and ratios aren't sums. Otherwise read the
note in the dialog.

**The 100% chart or waterfall is dimmed.** The measure is an average, a distinct count or a ratio. Pick another chart
or measure.

**Chart image (PNG) is dimmed.** It is off for the table, KPI tiles and small multiples. Use PDF (server).

**The schedule dialog says "Save the file first".** Save the analysis, then create the schedule.

**A scheduled file says its rows may not match the screen.** Open the analysis and save it again.

**Can I undo after saving?** Yes, until you leave the page. Saving again then writes the older state.

**Can viewers change my analysis?** In View they can change prompt choices, filter or drill from menus, but they can
only save with Create Content and write permission on the file.

**Where are Analyzer's "show average" and "show total" choices?** In **Name and format… → Totals to show**.

Screenshots were taken with the SteelWheels sample cube, on a test server or in the Studio test harness with the same
sample data.
