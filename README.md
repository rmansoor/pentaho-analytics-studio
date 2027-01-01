# Analytics Studio

A Pentaho Server plugin (`analytics-studio`) that replaces **Analyzer**: drag-and-drop OLAP analysis on
Mondrian cubes (`IOlapService` / olap4j), 20+ chart types, `.xview` files, server PDF/CSV export and
scheduling. It also serves the Studio home page. Built on the Helix stack (React 19, TanStack Query,
Tailwind 4, Vite, `@helix/ui`); classic platform plugin (no OSGi); Pentaho Server 11.0 EE and 11.1 CE.

Reports and dashboards moved to their own plugins (2026-11-28): **studio-reporting** and
**studio-dashboards**.

## Part of the Studio plugin family

| Plugin | Repo | Owns |
|---|---|---|
| `analytics-studio` | `pentaho-analytics-studio` | Analysis (Analyzer replacement), `.xview`, Studio home page |
| `studio-reporting` | `pentaho-studio-reporting` | Reports (Interactive Reporting replacement), `.xtable`, Pentaho Reporting engine |
| `studio-dashboards` | `pentaho-studio-dashboards` | Dashboards (Dashboard Designer replacement), `.xboard` |

Shared code lives in `pentaho-studio-common` (a Java jar bundled into each plugin's `lib/`, and the
`@studio/common` web package linked as TypeScript source). Build it first:
`cd ../pentaho-studio-common/java && mvn -s ../../maven-config/settings.xml -Dpentaho.lib=… install`
and `cd ../pentaho-studio-common/web && npm install`.

## Build and deploy

```bash
./build.sh            # backend jar + web app -> dist/<plugin> (+ .zip); bundles studio-common
./deploy.sh           # copy into PENTAHO_SYSTEM (default ~/Downloads/pentaho-server/pentaho-solutions/system)
WEB_ONLY=1 ./deploy.sh  # web-only changes: no restart needed
```

`build.sh` reads `PENTAHO_LIB` (default the ~/Downloads/pentaho-server 11.1 install) and detects the
platform and Jackson versions from it. plugin.xml, Spring or jar changes need a server restart.

To refresh the user guide's screenshots (`docs/images/analysis-*.png`), run in `frontend` after `npm run build`:
`DOCS_SCREENSHOTS=1 npx playwright test -c playwright.mock.config.ts docs-screenshots`. Normal runs skip them.

The bean `xview.tableData` (studio-common `PluginTables` contract) lets studio-dashboards render analysis
and KPI widgets into dashboard PDFs.

## Menu entries appear on deploy

Studio declares its "New" actions once, in `plugin.xml` overlays, and both consoles pick them up from `GET /api/plugin-manager/overlays`. No console code changes per plugin.
- **PUC:** File › New › Studio Analysis, plus the Home "Create New" button (`startup.analyticsStudio`, `launch`). Studio Report and Studio Dashboard come from their own plugins' overlays.
- **Helix console:** New menu, below a divider (helix/console-foundation 482c33b707 and later). Entries open in `/console/content?url=…`. The list is cached per session, so reload the console after deploying a plugin.

## How it plugs in

- **plugin.xml:**
  - The `.xview` content type, with RUN and EDIT perspectives named `<ext>.view` and `<ext>.edit`. The bean-id prefix must equal the extension, because that is how `getPluginIdForType` maps a file to a plugin.
  - File › New menu items and Home "Create New" buttons in PUC.
- **plugin.spring.xml:**
  - `PluginFileContentGenerator` beans serve the single-page app for every perspective.
  - `JAXRSPluginServlet` serves the REST API at `/pentaho/plugin/analytics-studio/api/...`. Resource `@Path`s must start with `/analytics-studio/api`.
- **AnalysisLifecycleListener** (studio-common `ExtensionRegistrar`): registers `.xview` with the repository's mime resolver and converter handler, so `PUT /api/repo/files/...` accepts them. `GET .../api/system/status` re-checks and repairs the registration, and the editor calls it before every save.

### REST API

| Method | Path | Purpose |
|--------|------|---------|
| GET | `olap/cubes` | cubes the user may see |
| GET | `olap/cube?catalog&cube` | dimensions › hierarchies › levels, plus measures |
| GET | `olap/members?catalog&cube&level&search` | members, for filters and prompts |
| POST | `olap/query` `{catalog, mdx}` | runs a SELECT and returns a compact cell set |
| POST | `olap/drillthrough` `{catalog, mdx, limit}` | fact rows behind one cell (olap4j `Cell.drillThrough`) |
| POST | `export/{pdf\|csv}` `{file, chartPng?, choices?}` | server-rendered PDF (OpenPDF) or CSV of an analysis; `choices` are the viewer's prompt choices by filter id, checked by the server |
| GET | `system/status` | health check; ensures `.xview` is registered |

The Metadata (`meta/*`) API moved to studio-reporting.

Security:
- Every query runs as the signed-in user through the platform services, so Mondrian roles, model access and row-level security all apply.
- MDX is limited to SELECT statements, which gives the same reach as the platform's own XMLA endpoint.
- Writes send the CSRF token from `/api/csrf/token` when the server has CSRF protection on, as 11.1 does.

## Scheduling

`.xview` declares SCHEDULE_NEW/EDIT and BACKGROUND and registers `xview.backgroundExecution` (`AnalysisBackgroundAction`, on studio-common `TableBackgroundAction`).
- **Execution snapshot:** on save, the editor stores the generated MDX in the file's `exec` block, so the server can run it without a browser. A schedule builds the query again from the file's definition (`SavedAnalysis` in studio-common) and runs the stored one only when it can't.
- **Output:** PDF by default, or CSV via `options.scheduleFormat`. It goes to the chosen folder and can also be emailed (`_SCH_EMAIL_*` parameters).
- **Where to schedule from:** the Studio header (calendar icon), PUC's Schedule…, or the Helix Schedules page.

## Known gaps

- **Geo maps:** countries (Natural Earth 1:110m) and US states (US Atlas, codes or names), bundled. There are no other countries' regions, no cities and no point maps. Unmatched names are listed under the map.
- **Small multiples:** each chart scales on its own; there is no shared-scale option.
- **Date-relative filters:** need the level's `AnalyzerDateFormat` annotation in the Mondrian schema, the same as Analyzer. Without it, use "First / last N".
- **Drill-through:** applies every filter as the viewer sees it (studio-common `lib/details.ts`). A Top N, last N or measure filter that keeps more than 1,000 members isn't applied: the dialog names it and asks before showing rows.
- **Totals:** subtotals, column totals and the grand total on screen are the cube's own values (studio-common `lib/totals.ts`). Ranks, running totals, shares of a measure that can't be added up, and trends over periods that are totalled away have none, so those cells are blank. The server's PDF, CSV and scheduled output show the same table (`PivotBuilder` in studio-common); an old stored query that can't be rebuilt gives plain rows and a note.
- **Exports:** `.xlsx` and CSV are built in the browser, and PDF is rendered on the server. Japanese, Chinese and Korean text in PDFs uses the reader's own fonts, and Arabic, Hebrew and Indic scripts aren't supported.
- **Platform:** no "apply calculated measure to data source".

<!-- CWBA-1318 probe: docs-only change, do not merge -->
