package org.pentaho.studio.olap;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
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

  @Test
  void drillThroughReturnsOnlyFieldsTheRoleSeesInFull() {
    // CWBA-146 review: [Customers] hidden from the role isn't described by its connection at all; [Product] is
    // only partly granted (some members), so its fact rows could name members outside the grant
    java.util.Map<String, String> described = new java.util.HashMap<>();
    described.put( "[Markets].[Country]", "[Markets]" );
    described.put( "[Product].[Line]", "[Product]" );
    described.put( "[Measures].[Quantity]", "[Measures]" );
    java.util.function.Predicate<String> seesAll = h -> h.equals( "[Markets]" ) || h.equals( "[Measures]" );
    OlapResource.FieldCheck c = OlapResource.checkFields(
      java.util.List.of( "[Markets].[Country]", "[Customers].[Customer]", "[Product].[Line]", "[Measures].[Quantity]" ), described, seesAll );
    assertEquals( java.util.List.of( "[Markets].[Country]", "[Measures].[Quantity]" ), c.allowed );
    assertEquals( java.util.List.of( "[Customers].[Customer]", "[Product].[Line]" ), c.omitted );
    // the statement is built from the allowed fields only
    assertEquals( "DRILLTHROUGH MAXROWS 11 SELECT 1 RETURN [Markets].[Country], [Measures].[Quantity]",
      OlapResource.drillThroughStatement( "SELECT 1", 10, c.allowed ) );
  }

  @Test
  void aConnectionWhoseRoleCantBeReadGetsNoFields() throws Exception {
    // not Mondrian, or unwrapping fails: every field is refused, and drill-through falls back to the default columns
    org.olap4j.OlapConnection con = (org.olap4j.OlapConnection) java.lang.reflect.Proxy.newProxyInstance(
      getClass().getClassLoader(), new Class<?>[] { org.olap4j.OlapConnection.class },
      ( proxy, method, args ) -> {
        if ( method.getName().equals( "unwrap" ) ) {
          throw new java.sql.SQLException( "not a Mondrian connection" );
        }
        return null;
      } );
    assertFalse( OlapResource.roleSeesAll( con, null ).test( "[Markets]" ) );
  }

  @Test
  void theCubeComesFromTheFromClause() {
    assertEquals( "SteelWheelsSales", OlapResource.cubeOf( "SELECT {[Measures].[Sales]} ON 0 FROM [SteelWheelsSales] WHERE ([Markets].[EMEA])" ) );
    assertEquals( "Sales]2", OlapResource.cubeOf( "select x on 0\nfrom   [Sales]]2]" ) );
    assertNull( OlapResource.cubeOf( "SELECT 1" ) );
    assertNull( OlapResource.cubeOf( null ) );
  }
}
