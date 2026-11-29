package org.pentaho.studio.analysis;

import com.fasterxml.jackson.databind.JsonNode;
import org.pentaho.studio.common.PluginTables;
import org.pentaho.studio.render.StudioParams;
import org.pentaho.studio.render.TableData;

/**
 * Bean {@code xview.tableData}: runs an analysis for another plugin (studio-dashboards renders analysis and
 * KPI widgets into dashboard PDFs with it). See {@link PluginTables} for the contract.
 */
public class AnalysisTableProvider extends PluginTables.Provider {
  @Override
  protected TableData table( JsonNode file, StudioParams params ) throws Exception {
    return new AnalysisExecutor().toTable( file, params );
  }
}
