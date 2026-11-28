package org.pentaho.studio.prd;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.pentaho.reporting.engine.classic.core.function.ItemSumFunction;
import org.pentaho.reporting.engine.classic.wizard.model.DetailFieldDefinition;
import org.pentaho.reporting.engine.classic.wizard.model.GroupDefinition;
import org.pentaho.studio.util.Json;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ReportCompilerTest {
  private static final JsonNode FILE = Json.parse( "{\"kind\":\"report\",\"title\":\"Sales by territory\","
    + "\"groups\":[{\"id\":\"g1\",\"column\":\"BC_CUSTOMER_W_TER_TERRITORY\",\"caption\":\"Territory\"}],"
    + "\"columns\":["
    + "{\"column\":\"BC_PRODUCTS_PRODUCTLINE\",\"caption\":\"Product line\",\"dataType\":\"STRING\",\"summary\":\"NONE\"},"
    + "{\"column\":\"BC_ORDERDETAILS_TOTAL\",\"caption\":\"Sales\",\"dataType\":\"NUMERIC\",\"summary\":\"SUM\","
    + "\"format\":{\"category\":\"currency\",\"decimals\":2,\"currencySymbol\":\"$\"}}]}" );

  @Test
  void mapsGroupsAndDetails() {
    GroupDefinition[] g = ReportCompiler.groups( FILE );
    assertEquals( 1, g.length );
    assertEquals( "BC_CUSTOMER_W_TER_TERRITORY", g[ 0 ].getField() );
    assertEquals( "Territory", g[ 0 ].getDisplayName() );
    DetailFieldDefinition[] d = ReportCompiler.details( FILE );
    assertEquals( 2, d.length );
    assertNull( d[ 0 ].getAggregationFunction() );
    assertEquals( ItemSumFunction.class, d[ 1 ].getAggregationFunction() );
    assertEquals( "'$'#,##0.00", d[ 1 ].getDataFormat() );
  }

  @Test
  void formats() {
    assertEquals( "#,##0.0%", ReportCompiler.dataFormat( Json.parse( "{\"category\":\"percent\",\"decimals\":1}" ), "NUMERIC" ) );
    assertEquals( "#,##0", ReportCompiler.dataFormat( Json.parse( "{\"category\":\"number\",\"decimals\":0}" ), "NUMERIC" ) );
    assertNull( ReportCompiler.dataFormat( Json.parse( "{\"category\":\"default\"}" ), "NUMERIC" ) );
    assertNull( ReportCompiler.dataFormat( Json.parse( "{\"category\":\"number\"}" ), "STRING" ) );
  }
}
