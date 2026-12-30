/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

package com.crosswalkdata.studio.analysis;

import com.fasterxml.jackson.databind.JsonNode;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.pentaho.studio.common.TableBackgroundAction;
import org.pentaho.studio.mdx.CubeModel;
import org.pentaho.studio.render.PdfCharts;
import org.pentaho.studio.render.StudioParams;
import org.pentaho.studio.render.TableData;
import org.pentaho.studio.util.Json;

import java.util.Set;
import java.util.function.IntPredicate;

/**
 * Scheduler / "Run in background" action for .xview (bean {@code xview.backgroundExecution}). Its PDF draws the chart
 * with studio-common's chart kernel, as the browser does (CWBA-805).
 */
public class AnalysisBackgroundAction extends TableBackgroundAction {
  private static final Log LOG = LogFactory.getLog( AnalysisBackgroundAction.class );
  /** The charts that add values up, which need to know which measures may be (CWBA-411) */
  private static final Set<String> SUMS = Set.of( "pctColumn", "pctBar", "waterfall" );

  @Override
  protected TableData table( JsonNode file, StudioParams params ) throws Exception {
    return executor().runSaved( file, params, today() );
  }

  /** The executor, as the schedule's owner; replaceable in tests. */
  AnalysisExecutor executor() {
    return new AnalysisExecutor();
  }

  @Override
  protected String label() {
    return "Analytics Studio";
  }

  /** The pdf-chart-* limits, when an administrator sets them; without the file the kernel's defaults apply. */
  @Override
  protected String chartSettings() {
    return "analytics-studio/settings.xml";
  }

  /** The cube's sums and counts, as the schedule's owner may see the cube; nothing when it can't be read. */
  @Override
  protected IntPredicate additive( JsonNode file, TableData t ) {
    if ( !SUMS.contains( t.view ) ) {
      return c -> false;
    }
    CubeModel cube = null;
    try {
      JsonNode meta = executor().describe( Json.text( file, "catalog", "" ), Json.text( file, "cube", "" ) );
      cube = meta == null ? null : new CubeModel( meta );
    } catch ( Exception | LinkageError e ) {
      LOG.warn( "the cube " + Json.text( file, "cube", "" ) + " couldn't be described, so the chart adds nothing up: " + e );
    }
    return PdfCharts.additive( t, file, cube );
  }
}
