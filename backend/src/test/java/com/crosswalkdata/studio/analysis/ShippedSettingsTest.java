/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

package com.crosswalkdata.studio.analysis;

import org.junit.jupiter.api.Test;
import org.pentaho.studio.render.ChartKernel;
import org.w3c.dom.Document;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The plugin ships settings.xml with every pdf-chart-* setting at the chart kernel's own default (CWBA-865). */
class ShippedSettingsTest {
  private static final Path FILE = Path.of( "..", "plugin", "settings.xml" );

  private static long value( Document d, String key ) {
    var nodes = d.getElementsByTagName( key );
    assertEquals( 1, nodes.getLength(), key + " is in plugin/settings.xml" );
    return Long.parseLong( nodes.item( 0 ).getTextContent().trim() );
  }

  @Test
  void shipsTheChartSettingsAtTheirDefaults() throws Exception {
    assertTrue( Files.isRegularFile( FILE ), "plugin/settings.xml exists" );
    DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
    f.setFeature( "http://apache.org/xml/features/disallow-doctype-decl", true );
    Document d = f.newDocumentBuilder().parse( new File( FILE.toString() ) );
    ChartKernel.configure( null );
    ChartKernel.Limits defaults = ChartKernel.get().limits();
    assertEquals( defaults.engines, value( d, "pdf-chart-engines" ) );
    assertEquals( defaults.waitMillis / 1000, value( d, "pdf-chart-wait-seconds" ) );
    assertEquals( defaults.timeoutMillis / 1000, value( d, "pdf-chart-timeout-seconds" ) );
    assertEquals( defaults.instructions, value( d, "pdf-chart-max-instructions" ) );
    assertEquals( defaults.maxCells, value( d, "pdf-chart-max-cells" ) );
  }

  @Test
  void theBackgroundActionReadsTheShippedFile() {
    assertEquals( "analytics-studio/settings.xml", new AnalysisBackgroundAction().chartSettings() );
  }
}
