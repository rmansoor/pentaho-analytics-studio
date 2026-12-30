/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

package com.crosswalkdata.studio.analysis;

import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/** CWBA-864: the server's messages for people come in the five languages, and none says Pentaho. */
class ServerTextsTest {
  private static final String[] LANGUAGES = { "", "_de", "_es", "_fr", "_zh_CN" };

  private static Properties bundle( String suffix ) throws Exception {
    try ( InputStream in = ServerTexts.class.getResourceAsStream( "messages" + suffix + ".properties" ) ) {
      assertNotNull( in, "messages" + suffix + ".properties" );
      Properties p = new Properties();
      p.load( new InputStreamReader( in, StandardCharsets.UTF_8 ) );
      return p;
    }
  }

  private static Set<String> placeholders( String s ) {
    Set<String> found = new TreeSet<>();
    Matcher m = Pattern.compile( "\\{\\d}" ).matcher( s );
    while ( m.find() ) {
      found.add( m.group() );
    }
    return found;
  }

  @Test
  void everyLanguageHasEveryTextWithTheSamePlaceholders() throws Exception {
    Properties english = bundle( "" );
    for ( String suffix : LANGUAGES ) {
      Properties p = bundle( suffix );
      assertEquals( english.stringPropertyNames(), p.stringPropertyNames(), "keys of messages" + suffix );
      for ( String key : english.stringPropertyNames() ) {
        assertEquals( placeholders( english.getProperty( key ) ), placeholders( p.getProperty( key ) ), suffix + " " + key );
        assertFalse( p.getProperty( key ).toLowerCase( Locale.ROOT ).contains( "pentaho" ), suffix + " " + key );
      }
    }
  }

  @Test
  void textsAreInTheUsersLanguageWithTheirValues() {
    assertEquals( "Territory takes one value", ServerTexts.text( Locale.ENGLISH, "choices.oneValue", "Territory" ) );
    assertEquals( "Gebiet nimmt nur einen Wert", ServerTexts.text( Locale.GERMAN, "choices.oneValue", "Gebiet" ) );
    assertEquals( "查询未按 地区 筛选", ServerTexts.text( Locale.forLanguageTag( "zh-CN" ), "choices.notFiltered", "地区" ) );
    // a language without texts, and a caption with a brace in it, both come out as they should
    assertEquals( "The query doesn't filter by {x}", ServerTexts.text( Locale.forLanguageTag( "ja" ), "choices.notFiltered", "{x}" ) );
  }
}
