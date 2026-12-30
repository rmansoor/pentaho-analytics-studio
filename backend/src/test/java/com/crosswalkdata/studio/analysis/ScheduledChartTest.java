/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

package com.crosswalkdata.studio.analysis;

import com.fasterxml.jackson.databind.JsonNode;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import org.junit.jupiter.api.Test;
import org.pentaho.studio.render.StudioParams;
import org.pentaho.studio.render.TableData;
import org.pentaho.studio.util.Json;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntPredicate;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A scheduled analysis's PDF draws its chart with studio-common's chart kernel (CWBA-805). */
class ScheduledChartTest {
  private static TableData sales( String view ) {
    TableData t = new TableData();
    t.title = "Sales by region";
    t.view = view;
    t.labelColumns = 1;
    t.headers.addAll( List.of( "Region", "Sales", "Price" ) );
    t.keys.addAll( List.of( "", "[Measures].[Sales]", "[Measures].[Price]" ) );
    t.numeric.addAll( List.of( false, true, true ) );
    t.addRow( TableData.RowKind.DATA, List.of( "East", "50", "2" ), new ArrayList<>( List.of( "East", 50d, 2d ) ) );
    t.addRow( TableData.RowKind.DATA, List.of( "West", "80", "3" ), new ArrayList<>( List.of( "West", 80d, 3d ) ) );
    return t;
  }

  private static final String FILE = "{\"title\":\"Sales\",\"catalog\":\"C\",\"cube\":\"Sales\",\"measures\":["
    + "{\"kind\":\"base\",\"base\":\"[Measures].[Sales]\",\"id\":\"s\"},{\"kind\":\"base\",\"base\":\"[Measures].[Price]\",\"id\":\"p\"}]}";

  private static AnalysisBackgroundAction action( TableData[] drawn, String view ) {
    return new AnalysisBackgroundAction() {
      @Override
      protected TableData table( JsonNode file, StudioParams params ) {
        drawn[ 0 ] = sales( view );
        return drawn[ 0 ];
      }

      @Override
      AnalysisExecutor executor() {
        return new AnalysisExecutor() {
          @Override
          protected JsonNode describe( String catalog, String cube ) throws Exception {
            return Json.MAPPER.readTree( "{\"measures\":[{\"uniqueName\":\"[Measures].[Sales]\",\"aggregator\":\"sum\"},"
              + "{\"uniqueName\":\"[Measures].[Price]\",\"aggregator\":\"avg\"}]}" );
          }
        };
      }
    };
  }

  @Test
  void thePdfHasTheChartAsVectors() throws Exception {
    TableData[] drawn = new TableData[ 1 ];
    AnalysisBackgroundAction a = action( drawn, "column" );
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    a.setVarArgs( new HashMap<>( Map.of( "outputFormat", "pdf" ) ) );
    a.setInputStream( new ByteArrayInputStream( FILE.getBytes( StandardCharsets.UTF_8 ) ) );
    a.setOutputStream( out );
    a.execute();
    assertNotNull( drawn[ 0 ].chartSvg, "drawn by the kernel" );
    assertNull( drawn[ 0 ].chartPng );
    byte[] pdf = out.toByteArray();
    assertTrue( new String( pdf, StandardCharsets.ISO_8859_1 ).contains( "/Subtype/Form" ) );
    String text = new PdfTextExtractor( new PdfReader( pdf ) ).getTextFromPage( 1 );
    assertTrue( text.contains( "East" ) && text.contains( "West" ), text );
  }

  @Test
  void a100PercentChartAddsUpTheSumsOnly() throws Exception {
    TableData[] drawn = new TableData[ 1 ];
    AnalysisBackgroundAction a = action( drawn, "pctColumn" );
    TableData t = sales( "pctColumn" );
    IntPredicate adds = a.additive( Json.MAPPER.readTree( FILE ), t );
    assertTrue( adds.test( 1 ), "Sales is a sum" );
    assertFalse( adds.test( 2 ), "Price is an average" );
    assertFalse( a.additive( Json.MAPPER.readTree( FILE ), sales( "column" ) ).test( 1 ), "a plain chart doesn't ask the cube" );
  }

  @Test
  void anUnreadableCubeAddsNothingUp() throws Exception {
    AnalysisBackgroundAction a = new AnalysisBackgroundAction() {
      @Override
      AnalysisExecutor executor() {
        return new AnalysisExecutor() {
          @Override
          protected JsonNode describe( String catalog, String cube ) {
            throw new IllegalStateException( "no access" );
          }
        };
      }
    };
    assertFalse( a.additive( Json.MAPPER.readTree( FILE ), sales( "waterfall" ) ).test( 1 ) );
  }

}
