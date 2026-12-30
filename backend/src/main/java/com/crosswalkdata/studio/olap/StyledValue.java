/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

package com.crosswalkdata.studio.olap;

/**
 * A cell's formatted value split from Mondrian's conditional form (CWBA-476).
 *
 * <p>A format string such as {@code IIf(x > 0.06, "|0.0%|style=red", "|0.0%|style=green")} makes Mondrian return
 * {@code |8.1%|style=red}: the text between the first two bars, then properties for the program that shows it.
 * Mondrian leaves them to that program, so the text is shown and the style becomes the cell's colour.</p>
 */
public final class StyledValue {
  /** The text to show. */
  public final String text;
  /** The style property ("red", "green", …), or null. */
  public final String style;

  private StyledValue( String text, String style ) {
    this.text = text;
    this.style = style;
  }

  /** Splits a formatted value; one without the leading bar comes back as it is. */
  public static StyledValue of( String formatted ) {
    if ( formatted == null || formatted.length() < 2 || formatted.charAt( 0 ) != '|' ) {
      return new StyledValue( formatted, null );
    }
    int end = formatted.indexOf( '|', 1 );
    if ( end < 0 ) {
      return new StyledValue( formatted, null );
    }
    String style = null;
    for ( String prop : formatted.substring( end + 1 ).split( "\\|" ) ) {
      int eq = prop.indexOf( '=' );
      if ( eq > 0 && prop.substring( 0, eq ).trim().equalsIgnoreCase( "style" ) ) {
        String v = prop.substring( eq + 1 ).trim();
        if ( v.length() >= 2 && ( v.charAt( 0 ) == '\'' || v.charAt( 0 ) == '"' ) && v.charAt( v.length() - 1 ) == v.charAt( 0 ) ) {
          v = v.substring( 1, v.length() - 1 );
        }
        style = v.isEmpty() ? null : v;
      }
    }
    return new StyledValue( formatted.substring( 1, end ), style );
  }

  /** The text of a formatted value, without Mondrian's style properties. */
  public static String text( String formatted ) {
    return of( formatted ).text;
  }
}
