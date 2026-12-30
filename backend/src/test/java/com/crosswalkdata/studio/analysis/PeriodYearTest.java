/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

package com.crosswalkdata.studio.analysis;

import org.junit.jupiter.api.Test;
import org.olap4j.metadata.Member;

import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** CWBA-850: a KPI's period in a dashboard PDF names its year, as the browser does ("May 2005"). */
class PeriodYearTest {

  private static Member member( String uniqueName, String caption ) {
    return (Member) Proxy.newProxyInstance( Member.class.getClassLoader(), new Class<?>[] { Member.class }, ( proxy, method, args ) -> {
      switch ( method.getName() ) {
        case "getUniqueName":
          return uniqueName;
        case "getCaption":
          return caption;
        default:
          throw new UnsupportedOperationException( method.getName() );
      }
    } );
  }

  @Test
  void aMonthGetsItsYearAndOtherCaptionsStayAsTheyAre() {
    assertEquals( "May 2005", AnalysisExecutor.withYear( member( "[Time].[2005].[QTR2].[May]", "May" ) ) );
    assertEquals( "2005", AnalysisExecutor.withYear( member( "[Time].[2005]", "2005" ) ) );
    assertEquals( "QTR2 2005", AnalysisExecutor.withYear( member( "[Time].[2005].[QTR2]", "QTR2 2005" ) ) );
    assertEquals( "QTR2 2005", AnalysisExecutor.withYear( member( "[Time].[2005].[QTR2]", "QTR2" ) ) );
    assertEquals( "Classic Cars", AnalysisExecutor.withYear( member( "[Product].[Classic Cars]", "Classic Cars" ) ) );
    assertEquals( "Week 12", AnalysisExecutor.withYear( member( "[Time.Weekly].[W12]", "Week 12" ) ) );
  }
}
