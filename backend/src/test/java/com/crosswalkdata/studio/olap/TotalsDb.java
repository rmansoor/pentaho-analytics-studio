/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

package com.crosswalkdata.studio.olap;

import org.olap4j.OlapConnection;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.Properties;

/**
 * The in-memory sales database behind totals-cube.xml and roles-cube.xml, shared by the test classes that use it:
 * made once for the test run and kept, like {@link ServerJars}. No test changes it. Mondrian's caches and connection
 * pools live as long as the server's jars do, so the database they point at mustn't go away under them.
 */
final class TotalsDb {

  static final String URL = "jdbc:hsqldb:mem:totals";

  private TotalsDb() {
  }

  private static Connection db;

  /** The database, made on first use. */
  static synchronized void open() throws Exception {
    if ( db != null ) {
      return;
    }
    db = DriverManager.getConnection( URL, "sa", "" );
    try ( Statement s = db.createStatement() ) {
      for ( String sql : new String[] { "create table M (MID int, T varchar(20), C varchar(20))", "create table P (PID int, L varchar(20))", "create table Y (Y int)",
        "create table MONTHS (TID int, YY int, MM int)", "create table FM (MID int, TID int, CUST int, AMT double, COST double)",
        "insert into MONTHS values (1,2003,1),(2,2003,2),(3,2004,1),(4,2004,2)",
        "insert into FM values (1,1,1,100,60),(1,2,1,1000,10),(1,3,2,300,150),(2,1,1,80,70),(2,4,3,2000,10),(4,1,9,700,600),(4,3,9,10,5),(4,4,8,4000,30)",
        "create table F (MID int, PID int, Y int, CUST int, AMT double, COST double)",
        "insert into M values (1,'EMEA','France'),(2,'EMEA','Spain'),(3,'EMEA','Italy'),(4,'NA','USA'),(5,'NA','Canada')",
        "insert into P values (1,'Cars'),(2,'Planes'),(3,'Ships')", "insert into Y values (2003),(2004)",
        // buyers repeat across countries, lines and years, so their counts never add up
        "insert into F values (1,1,2003,1,100,60),(1,1,2003,2,50,40),(1,2,2004,1,300,150),(2,1,2003,1,80,70),(2,3,2004,3,20,10),(3,1,2004,2,500,100),"
          + "(4,1,2003,9,700,600),(4,2,2004,9,10,5),(4,3,2004,8,90,30),(5,1,2003,8,40,39),(5,1,2004,7,60,30)",
        // sales without an amount or a cost: an average and its count leave them out, so sum / count is the average only where
        // the count counts amounts, not rows (CWBA-416). They change no other measure.
        "insert into F values (1,2,2004,1,null,null),(4,1,2003,9,null,null),(2,1,2003,1,null,null)" } ) {
        s.execute( sql );
      }
    }
  }

  /** totals-cube.xml on this database, through the server's Mondrian, as a role ({@code null}: none). */
  static OlapConnection connect( String role, String more ) throws Exception {
    open();
    String url = "jdbc:mondrian:Jdbc=" + URL + ";JdbcUser=sa;JdbcPassword=;Catalog=" + new File( "src/test/resources/totals-cube.xml" ).toURI() + ";"
      + ( role == null ? "" : "Role=" + role + ";" ) + more;
    return ServerJars.driver().connect( url, new Properties() ).unwrap( OlapConnection.class );
  }
}
