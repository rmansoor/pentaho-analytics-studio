package org.pentaho.studio.render;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.pentaho.studio.util.Json;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DashboardRendererTest {
  static {
    System.setProperty( "java.awt.headless", "true" );
  }

  private static final JsonNode DASH = Json.parse( "{\"kind\":\"dashboard\",\"title\":\"Ops\",\"rowHeight\":40,"
    + "\"parameters\":[{\"name\":\"Territory\",\"label\":\"Territory\",\"defaults\":[{\"u\":\"[Markets].[EMEA]\",\"c\":\"EMEA\"}]}],"
    + "\"widgets\":["
    + "{\"id\":\"t\",\"type\":\"text\",\"title\":\"Intro\",\"showTitle\":false,\"x\":0,\"y\":0,\"w\":12,\"h\":2,\"text\":\"# Sales for {Territory}\"},"
    + "{\"id\":\"a\",\"type\":\"analysis\",\"title\":\"By territory\",\"showTitle\":true,\"x\":0,\"y\":2,\"w\":6,\"h\":6,\"path\":\"/a.xview\"},"
    + "{\"id\":\"k\",\"type\":\"kpi\",\"title\":\"KPIs\",\"showTitle\":true,\"x\":6,\"y\":2,\"w\":6,\"h\":3,\"path\":\"/a.xview\"},"
    + "{\"id\":\"p\",\"type\":\"prompt\",\"title\":\"Pick\",\"x\":6,\"y\":5,\"w\":6,\"h\":2},"
    + "{\"id\":\"r\",\"type\":\"report\",\"title\":\"Missing\",\"showTitle\":true,\"x\":0,\"y\":8,\"w\":12,\"h\":4,\"path\":\"/gone.xtable\"}],"
    + "\"exec\":{\"widgets\":{\"a\":{\"mdx\":\"snap\"}}}}" );

  @Test
  void rendersAllWidgetKindsAndSurvivesBrokenOnes() throws Exception {
    List<String> seen = new ArrayList<>();
    StudioExecutor stub = new StudioExecutor() {
      @Override
      public TableData toTable( JsonNode file, StudioParams params ) {
        seen.add( file.path( "exec" ).path( "mdx" ).asText() + "|" + params.get( "Territory" ).get( 0 ).c );
        TableData t = AlertRuleTest.table( true );
        t.view = "column";
        return t;
      }
    };
    DashboardRenderer r = new DashboardRenderer( stub, path -> {
      if ( path.equals( "/gone.xtable" ) ) {
        throw new Json.BadRequest( "/gone.xtable was not found" );
      }
      return Json.parse( "{\"kind\":\"analysis\",\"exec\":{\"mdx\":\"live\"}}" );
    } );
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    r.pdf( DASH, StudioParams.parse( "{\"Territory\":[{\"u\":\"[Markets].[NA]\",\"c\":\"NA\"}]}" ), out );
    byte[] pdf = out.toByteArray();
    assertTrue( new String( pdf, 0, 5, StandardCharsets.US_ASCII ).startsWith( "%PDF" ) );
    assertTrue( pdf.length > 5000, "expected an embedded chart image, got " + pdf.length + " bytes" );
    // the bound widget used the dashboard snapshot, the KPI widget the live file; both got the schedule's value
    assertEquals( List.of( "snap|NA", "live|NA" ), seen );
    Path dir = Path.of( "target" );
    Files.createDirectories( dir );
    Files.write( dir.resolve( "dashboard-test.pdf" ), pdf );
  }

  @Test
  void defaultsApplyWithoutOverrides() {
    StudioParams p = DashboardRenderer.effectiveParams( DASH, StudioParams.none() );
    assertEquals( "EMEA", p.get( "Territory" ).get( 0 ).c );
    assertEquals( "Sales for EMEA, All", DashboardRenderer.interpolate( "Sales for {Territory}, {Other}", p ) );
  }

  @Test
  void chartImages() throws Exception {
    TableData t = AlertRuleTest.table( true );
    for ( String v : List.of( "column", "bar", "stackedColumn", "line", "area", "pie", "donut" ) ) {
      t.view = v;
      assertNotNull( ChartImages.png( t, 400, 240 ), v );
    }
    t.view = "treemap";
    assertNull( ChartImages.png( t, 400, 240 ) );
  }
}
