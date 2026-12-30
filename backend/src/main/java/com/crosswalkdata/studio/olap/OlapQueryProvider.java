/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

package com.crosswalkdata.studio.olap;

import com.fasterxml.jackson.databind.JsonNode;
import org.pentaho.studio.common.NoDataAccess;
import org.pentaho.studio.common.PluginQueries;
import org.pentaho.studio.util.Json;

/**
 * Bean {@code xview.query} (CWBA-140): one MDX query for another plugin, exactly as {@code POST olap/query} runs
 * it, in the calling user's session. Studio Dashboards uses it to answer a dashboard's widget queries in one
 * request. See {@link PluginQueries} for the contract.
 *
 * <p>{@code {"describe": {"catalog", "cube"}}} instead answers the cube's tree as {@code GET olap/cube} does, for the
 * user (CWBA-151: the widget assistant builds what the language model sees from it on the server, rather than
 * trusting the browser's copy). An unknown or hidden cube is a {@link SecurityException}.</p>
 */
public class OlapQueryProvider extends PluginQueries.Provider {
  @Override
  protected Object query( JsonNode request ) throws Exception {
    JsonNode describe = request.path( "describe" );
    if ( describe.isObject() ) {
      String catalog = Json.text( describe, "catalog", null );
      String cube = Json.text( describe, "cube", null );
      if ( catalog == null || cube == null ) {
        throw new Json.BadRequest( "describe needs catalog and cube" );
      }
      Object out = new OlapResource().describeCube( catalog, cube );
      if ( out == null ) {
        throw new NoDataAccess( cube );
      }
      return out;
    }
    try {
      return new OlapResource().runQuery( request );
    } catch ( Json.BadRequest | NoDataAccess e ) {
      throw e;
    } catch ( Exception e ) {
      throw new IllegalStateException( OlapResource.rootMessage( e ), e );
    }
  }
}
