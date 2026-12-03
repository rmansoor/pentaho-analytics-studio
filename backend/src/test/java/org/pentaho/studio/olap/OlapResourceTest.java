package org.pentaho.studio.olap;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OlapResourceTest {
  @Test
  void retriesOnlyMondriansIterationLimitFailure() {
    assertTrue( OlapResource.isTransient( new RuntimeException( "wrapped",
      new IllegalStateException( "Mondrian Error:Internal error: Query required more than 12 iterations" ) ) ) );
    assertFalse( OlapResource.isTransient( new RuntimeException( "Mondrian Error:MDX object '[Markets].[Nowhere]' not found in cube" ) ) );
    assertFalse( OlapResource.isTransient( new RuntimeException( (String) null ) ) );
  }

  @Test
  void drillThroughFieldsAreBracketedLevelOrMeasureNamesOnly() {
    assertTrue( OlapResource.isFieldName( "[Markets].[Country]" ) );
    assertTrue( OlapResource.isFieldName( "[Measures].[Quantity]" ) );
    assertTrue( OlapResource.isFieldName( "[Time].[Time].[Months]" ) );
    assertFalse( OlapResource.isFieldName( "[Markets]" ) );
    assertFalse( OlapResource.isFieldName( "[Markets].[Country]; DROP" ) );
    assertFalse( OlapResource.isFieldName( "Name([Markets].[Country])" ) );
    assertFalse( OlapResource.isFieldName( "[Markets].[Coun]]try]" ) );
    assertFalse( OlapResource.isFieldName( "" ) );
    assertFalse( OlapResource.isFieldName( null ) );
  }

  @Test
  void drillThroughStatementAsksForOneRowMoreThanShown() {
    assertEquals( "DRILLTHROUGH MAXROWS 501 SELECT {[Measures].[Sales]} ON COLUMNS FROM [SteelWheelsSales] RETURN [Markets].[Country], [Measures].[Quantity]",
      OlapResource.drillThroughStatement( "  SELECT {[Measures].[Sales]} ON COLUMNS FROM [SteelWheelsSales] ", 500, List.of( "[Markets].[Country]", "[Measures].[Quantity]" ) ) );
  }
}
