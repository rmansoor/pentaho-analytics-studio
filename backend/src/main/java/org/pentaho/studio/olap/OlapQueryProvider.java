package org.pentaho.studio.olap;

import com.fasterxml.jackson.databind.JsonNode;
import org.pentaho.studio.common.PluginQueries;
import org.pentaho.studio.util.Json;

/**
 * Bean {@code xview.query} (CWBA-140): one MDX query for another plugin, exactly as {@code POST olap/query} runs
 * it, in the calling user's session. Studio Dashboards uses it to answer a dashboard's widget queries in one
 * request. See {@link PluginQueries} for the contract.
 */
public class OlapQueryProvider extends PluginQueries.Provider {
  @Override
  protected Object query( JsonNode request ) throws Exception {
    try {
      return new OlapResource().runQuery( request );
    } catch ( Json.BadRequest e ) {
      throw e;
    } catch ( Exception e ) {
      throw new IllegalStateException( OlapResource.rootMessage( e ), e );
    }
  }
}
