/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

package com.crosswalkdata.studio.olap;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.olap4j.OlapConnection;
import com.crosswalkdata.studio.analysis.AnalysisExecutor;
import org.pentaho.studio.render.StudioParams;
import org.pentaho.studio.render.TableData;
import org.pentaho.studio.util.Json;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * CWBA-407 on a real cube with data for January and February of 2003 and 2004: one saved file, run on different days,
 * reads the periods of those days and names them.
 */
class RelativeDateRunTest {
  /** As on the Pentaho server: a member the cube doesn't have is ignored, not an error. */
  private static final String IGNORE = "IgnoreInvalidMembersDuringQuery";

  private static ClassLoader before;
  private static boolean ignoredBefore;

  @BeforeAll
  static void start() throws Exception {
    TotalsDb.open();
    before = ServerJars.enter();
    ignoredBefore = ServerJars.setMondrianFlag( IGNORE, true );
  }

  @AfterAll
  static void stop() throws Exception {
    ServerJars.setMondrianFlag( IGNORE, ignoredBefore );
    ServerJars.leave( before );
  }

  /** Amount by territory, saved in February 2003, before CWBA-407: no {@code exec.dates}. */
  private static JsonNode file( int count, boolean current, String asOf, String month ) {
    String set = current ? "{[Time]." + month + ".Lag(" + ( count - 1 ) + ") : [Time]." + month + "}" : "{[Time]." + month + ".Lag(" + count + ") : [Time]." + month + ".Lag(1)}";
    String filter = "Month: last " + count + ( current ? "" : " before current" ) + ( asOf == null ? "" : " as of " + asOf );
    return Json.parse( "{\"title\":\"t\",\"catalog\":\"Totals\",\"cube\":\"Monthly sales\",\"rows\":[{\"level\":\"[Markets].[Territory]\",\"hierarchy\":\"[Markets]\",\"caption\":\"Territory\"}],"
      + "\"filters\":[{\"kind\":\"relativeDate\",\"level\":\"[Time].[Months]\",\"hierarchy\":\"[Time]\",\"caption\":\"Month\",\"count\":" + count + ",\"includeCurrent\":" + current
      + ",\"dateFormat\":\"[yyyy].[M]\"" + ( asOf == null ? "" : ",\"asOf\":\"" + asOf + "\"" ) + "}],"
      + "\"exec\":{\"mdx\":\"SELECT {[Measures].[Amount]} ON COLUMNS, NON EMPTY [Markets].[Territory].Members ON ROWS FROM [Monthly sales] WHERE {" + set + "}\","
      + "\"totalsMdx\":\"SELECT {[Measures].[Amount]} ON COLUMNS FROM [Monthly sales] WHERE {" + set + "}\",\"measureCaptions\":{},"
      + "\"filterText\":\"Territory is not X; " + filter + "\",\"filterParts\":[{\"text\":\"Territory is not X\"},{\"text\":\"" + filter + "\"}],\"params\":[]}}" );
  }

  private static TableData run( JsonNode file, String day ) throws Exception {
    return new AnalysisExecutor() {
      @Override
      protected OlapConnection connect( String catalog ) throws Exception {
        return TotalsDb.connect( null, "" );
      }
    }.toTable( file, StudioParams.none(), day == null ? null : LocalDate.parse( day ) );
  }

  private static List<Object> amounts( TableData t ) {
    List<Object> out = new ArrayList<>();
    t.rows.forEach( r -> out.add( r.raw.get( 1 ) ) );
    return out;
  }

  @Test
  void theSameFileOnTwoDaysGivesTwoPeriods() throws Exception {
    JsonNode f = file( 1, true, null, "[2003].[2]" );
    TableData then = run( f, "2003-01-20" );
    assertEquals( List.of( 180.0, 700.0, 880.0 ), amounts( then ), "EMEA, NA and the grand total of January 2003" );
    assertEquals( "Territory is not X; Month: last 1 (2003 1)", then.subtitle );
    TableData later = run( f, "2004-02-03" );
    assertEquals( List.of( 2000.0, 4000.0, 6000.0 ), amounts( later ), "and of February 2004" );
    assertEquals( "Territory is not X; Month: last 1 (2004 2)", later.subtitle );
  }

  @Test
  void theFirstAndLastPeriodAreNamed() throws Exception {
    TableData t = run( file( 3, true, null, "[2003].[2]" ), "2004-02-03" );
    assertEquals( List.of( 3300.0, 4010.0, 7310.0 ), amounts( t ) );
    assertEquals( "Territory is not X; Month: last 3 (2003 2 to 2004 2)", t.subtitle );
    TableData before = run( file( 1, false, null, "[2003].[2]" ), "2004-02-03" );
    assertEquals( List.of( 300.0, 10.0, 310.0 ), amounts( before ) );
    assertEquals( "Territory is not X; Month: last 1 before current (2004 1)", before.subtitle );
  }

  @Test
  void anAsOfDateStaysFixed() throws Exception {
    TableData t = run( file( 1, true, "2003-02-28", "[2003].[2]" ), "2004-02-03" );
    assertEquals( List.of( 1000.0, 1000.0 ), amounts( t ) );
    assertEquals( "Territory is not X; Month: last 1 as of 2003-02-28 (2003 2)", t.subtitle );
  }

  @Test
  void anExportFromTheScreenKeepsItsDates() throws Exception {
    TableData t = run( file( 1, true, null, "[2003].[2]" ), null );
    assertEquals( List.of( 1000.0, 1000.0 ), amounts( t ) );
    assertEquals( "Territory is not X; Month: last 1 (2003 2)", t.subtitle );
  }

  @Test
  void aPeriodTheCubeDoesntHaveIsSaid() throws Exception {
    TableData t = run( file( 1, true, null, "[2003].[2]" ), "2026-12-16" );
    assertTrue( t.rows.stream().allMatch( r -> r.raw.get( 1 ) == null ), "nothing is made up: " + amounts( t ) );
    assertEquals( "Territory is not X; Month: last 1 (the cube doesn't have these periods; counted back from 2026 12)", t.subtitle );
  }
}
