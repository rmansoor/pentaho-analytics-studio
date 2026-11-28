# Analytics Studio

A Pentaho Server plugin that offers what **Analyzer**, **Interactive Reporting** and
**Dashboard Designer** do, rebuilt on the Helix stack: React 19, TanStack Query, Tailwind 4, Vite
and `@helix/ui` (Atlas tokens). It is a classic platform plugin (no OSGi) and runs on Pentaho
Server 11.0 (EE) and 11.1 (CE), inside the GWT console (PUC) and inside the Helix console.

| Workspace | Replaces | Data source | File |
|-----------|----------|-------------|------|
| Analysis  | Analyzer | Mondrian cubes (`IOlapService` / olap4j) | `.xview` |
| Report    | Interactive Reporting | Pentaho Metadata models (`MetadataQueryComponent`) | `.xtable` |
| Dashboard | Dashboard Designer | saved analyses and reports, prompts, other Pentaho content | `.xboard` |

## Build and deploy

```bash
./build.sh                      # backend jar + web app -> dist/analytics-studio (+ .zip)
./deploy.sh                     # copy to the default server's pentaho-solutions/system
PENTAHO_SYSTEM=/path/to/pentaho-solutions/system ./deploy.sh
WEB_ONLY=1 ./deploy.sh          # web changes only: picked up without a restart
```

- **Backend:** compiles against the target server's own jars. Set `PENTAHO_LIB` to `<server>/tomcat/webapps/pentaho/WEB-INF/lib` (it defaults to the local 11.0 install). Changes to plugin.xml, the Spring config or the jar need a server restart.
- **Frontend:** `cd frontend && npm run dev` proxies `/pentaho` to `PENTAHO_URL` (default http://localhost:8081). `npm test` runs the MDX, pivot and report unit tests.
- **`@helix/ui`:** linked from `../pentaho-platform/helix-console/packages/ui` (branch `helix/console-foundation`), with `vite.config.ts` deduping React. If Helix publishes or vendors the package, change the dependency in `frontend/package.json`.

## Menu entries appear on deploy

Studio declares its "New" actions once, in `plugin.xml` overlays, and both consoles pick them up from `GET /api/plugin-manager/overlays`. No console code changes per plugin.
- **PUC:** File › New › Studio Analysis / Report / Dashboard, plus the Home "Create New" buttons (`startup.analyticsStudio`, `launch`).
- **Helix console:** New menu, below a divider (helix/console-foundation 482c33b707 and later). Entries open in `/console/content?url=…`. The list is cached per session, so reload the console after deploying a plugin.

## How it plugs in

- **plugin.xml:**
  - The three content types. Each has RUN and EDIT perspectives named `<ext>.view` and `<ext>.edit`. The bean-id prefix must equal the extension, because that is how `getPluginIdForType` maps a file to a plugin.
  - File › New menu items and Home "Create New" buttons in PUC.
- **plugin.spring.xml:**
  - `PluginFileContentGenerator` beans serve the single-page app for every perspective.
  - `JAXRSPluginServlet` serves the REST API at `/pentaho/plugin/analytics-studio/api/...`. Resource `@Path`s must start with `/analytics-studio/api`.
- **StudioLifecycleListener:** registers `.xview`, `.xtable` and `.xboard` with the repository's mime resolver and converter handler, so `PUT /api/repo/files/...` accepts them. `GET .../api/system/status` re-checks and repairs the registration, and the editor calls it before every save.

### REST API

| Method | Path | Purpose |
|--------|------|---------|
| GET | `olap/cubes` | cubes the user may see |
| GET | `olap/cube?catalog&cube` | dimensions › hierarchies › levels, plus measures |
| GET | `olap/members?catalog&cube&level&search` | members, for filters and prompts |
| POST | `olap/query` `{catalog, mdx}` | runs a SELECT and returns a compact cell set |
| POST | `olap/drillthrough` `{catalog, mdx, limit}` | fact rows behind one cell (olap4j `Cell.drillThrough`) |
| GET | `meta/models` | readable metadata models |
| GET | `meta/model?domain&model` | categories and columns |
| GET | `meta/values?domain&model&column&search` | distinct values |
| POST | `meta/query` | structured query: columns + aggregation, filters, sorts, limit, distinct |
| POST | `export/{pdf\|csv}` `{file, chartPng?}` | server-rendered PDF (OpenPDF) or CSV of a document |
| GET | `system/status` | health check; ensures the file types are registered |

Security:
- Every query runs as the signed-in user through the platform services, so Mondrian roles, model access and row-level security all apply.
- Metadata filter values become escaped literals (see `MqlFormula`). The browser never sends formula text.
- MDX is limited to SELECT statements, which gives the same reach as the platform's own XMLA endpoint.
- Writes send the CSRF token from `/api/csrf/token` when the server has CSRF protection on, as 11.1 does.

## Scheduling

`.xview` and `.xtable` declare SCHEDULE_NEW/EDIT and BACKGROUND, and register `xview.backgroundExecution` and `xtable.backgroundExecution` (`StudioBackgroundAction`).
- **Execution snapshot:** on save, the editor stores the generated MDX (analyses) or the structured query (reports) in the file's `exec` block, so the server can run it without a browser.
- **Output:** PDF by default, or CSV via `options.scheduleFormat`. It goes to the chosen folder and can also be emailed (`_SCH_EMAIL_*` parameters).
- **Where to schedule from:** the Studio header (calendar icon), PUC's Schedule…, or the Helix Schedules page.

## Known gaps

- **Geo maps:** countries (Natural Earth 1:110m) and US states (US Atlas, codes or names), bundled. There are no other countries' regions, no cities and no point maps. Unmatched names are listed under the map.
- **Small multiples:** each chart scales on its own; there is no shared-scale option.
- **Date-relative filters:** need the level's `AnalyzerDateFormat` annotation in the Mondrian schema, the same as Analyzer. Without it, use "First / last N".
- **Drill-through:** applies the clicked cell plus single-value filters only.
- **Totals:** subtotals and column totals are summed in the browser, for stored measures only. The grand-total row comes from the cube.
- **Exports:** `.xlsx` and CSV are built in the browser, and PDF is rendered on the server. Dashboards export per widget only and are not schedulable.
- **Platform:** no "apply calculated measure to data source". Scheduled reports use their saved filter and prompt values, and can't be given per-schedule parameters.
