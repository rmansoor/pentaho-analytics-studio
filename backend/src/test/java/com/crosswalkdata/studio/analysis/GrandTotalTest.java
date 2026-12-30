/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

package com.crosswalkdata.studio.analysis;

import org.junit.jupiter.api.Test;
import org.olap4j.OlapConnection;
import org.olap4j.OlapException;

import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.assertNull;

/** CWBA-409: a grand total the cube can't answer is left out of a PDF or schedule; it doesn't fail the report. */
class GrandTotalTest {
  @Test
  void aFailedTotalIsNullNotAnError() {
    OlapConnection refuses = (OlapConnection) Proxy.newProxyInstance( GrandTotalTest.class.getClassLoader(), new Class<?>[] { OlapConnection.class }, ( p, m, a ) -> {
      throw new OlapException( "The MDX function CURRENTMEMBER failed because the coordinate for the '[Time]' hierarchy contains a set" );
    } );
    assertNull( AnalysisExecutor.totals( refuses, "SELECT" ) );
  }
}
