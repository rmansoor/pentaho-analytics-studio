package org.pentaho.studio.analysis;

import com.fasterxml.jackson.databind.JsonNode;
import org.pentaho.studio.common.TableBackgroundAction;
import org.pentaho.studio.render.StudioParams;
import org.pentaho.studio.render.TableData;

/** Scheduler / "Run in background" action for .xview (bean {@code xview.backgroundExecution}). */
public class AnalysisBackgroundAction extends TableBackgroundAction {
  @Override
  protected TableData table( JsonNode file, StudioParams params ) throws Exception {
    return new AnalysisExecutor().runSaved( file, params, today() );
  }

  @Override
  protected String label() {
    return "Analytics Studio";
  }
}
