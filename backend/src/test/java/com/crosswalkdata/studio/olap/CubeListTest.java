/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

package com.crosswalkdata.studio.olap;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.olap4j.OlapConnection;
import org.pentaho.platform.api.engine.IPentahoSession;
import org.pentaho.platform.api.engine.PentahoAccessControlException;
import org.pentaho.platform.plugin.action.olap.IOlapService;
import org.pentaho.platform.plugin.action.olap.IOlapServiceException;
import org.pentaho.studio.common.NoDataAccess;
import org.pentaho.studio.util.Json;

import java.io.File;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** New analysis lists the cubes that the user's roles in the model allow (CWBA-485). The service lists the same ones for everybody. */
class CubeListTest {
  private static final List<String> OPENED = new ArrayList<>();

  private static ClassLoader before;

  @BeforeAll
  static void start() throws Exception {
    TotalsDb.open();
    before = ServerJars.enter();
  }

  @AfterAll
  static void stop() throws Exception {
    ServerJars.leave( before );
  }

  interface Opens {
    OlapConnection open() throws Exception;
  }

  private static OlapConnection as( String role ) throws Exception {
    String url = "jdbc:mondrian:Jdbc=" + TotalsDb.URL + ";JdbcUser=sa;JdbcPassword=;Catalog=" + new File( "src/test/resources/roles-cube.xml" ).toURI() + ";"
      + ( role == null ? "" : "Role=" + role + ";" );
    return ServerJars.driver().connect( url, new Properties() ).unwrap( OlapConnection.class );
  }

  /** What the platform throws for somebody who has none of the model's roles. */
  private static OlapConnection noRole() {
    throw new IOlapServiceException( new PentahoAccessControlException( "Access is denied because the roles of this user don't correspond" ) );
  }

  private static IOlapService.Catalog catalog( String name, List<String> roles, String... cubes ) {
    IOlapService.Catalog c = new IOlapService.Catalog( name, new ArrayList<>() );
    IOlapService.Schema s = new IOlapService.Schema( name, c, new ArrayList<>(), roles );
    c.schemas.add( s );
    for ( String cube : cubes ) {
      s.cubes.add( new IOlapService.Cube( cube, cube, s ) );
    }
    return c;
  }

  /** The model with roles, opened by {@code opens}, and one without. */
  private static OlapResource on( Opens opens ) {
    OPENED.clear();
    IOlapService service = (IOlapService) Proxy.newProxyInstance( CubeListTest.class.getClassLoader(), new Class<?>[] { IOlapService.class }, ( p, m, a ) -> switch ( m.getName() ) {
      case "getCatalogs" -> List.of( catalog( "Open", List.of(), "Sales" ), catalog( "Roles", List.of( "Finance" ), "Finance", "Clinical" ) );
      case "getCatalogNames" -> List.of( "Open", "Roles" );
      case "getConnection" -> {
        OPENED.add( (String) a[0] );
        yield opens.open();
      }
      default -> throw new UnsupportedOperationException( m.getName() );
    } );
    return new OlapResource() {
      @Override
      protected IOlapService olap() {
        return service;
      }

      @Override
      protected IPentahoSession session() {
        return null;
      }
    };
  }

  private static List<String> listed( Opens opens ) throws Exception {
    List<String> out = new ArrayList<>();
    Json.MAPPER.readTree( String.valueOf( on( opens ).cubes().getEntity() ) ).forEach( c -> out.add( c.path( "catalog" ).asText() + "/" + c.path( "cube" ).asText() ) );
    return out;
  }

  @Test
  void onlyTheCubesTheRoleAllowsAreListed() throws Exception {
    assertEquals( List.of( "Open/Sales", "Roles/Finance" ), listed( () -> as( "Finance" ) ) );
    assertEquals( List.of( "Roles" ), OPENED, "a model without roles needs no connection" );
    assertEquals( List.of( "Open/Sales", "Roles/Finance", "Roles/Clinical" ), listed( () -> as( null ) ) );
  }

  @Test
  void somebodyWithNoneOfTheRolesSeesNoneOfTheCubes() throws Exception {
    assertEquals( List.of( "Open/Sales" ), listed( CubeListTest::noRole ) );
  }

  @Test
  void openingOneAnywayIsRefusedLikeAnyOtherWithoutAccess() {
    assertEquals( new NoDataAccess( "Roles" ).getMessage(), assertThrows( NoDataAccess.class, () -> on( CubeListTest::noRole ).connect( "Roles" ) ).getMessage() );
    assertEquals( 403, on( CubeListTest::noRole ).cube( "Roles", "Finance" ).getStatus() );
    assertEquals( 403, on( () -> as( "Finance" ) ).cube( "Roles", "Clinical" ).getStatus() );
  }

  @Test
  void aModelThatCantBeReadNowStaysListed() throws Exception {
    assertEquals( List.of( "Open/Sales", "Roles/Finance", "Roles/Clinical" ), listed( () -> {
      throw new IOlapServiceException( "the database doesn't answer" );
    } ) );
  }
}
