package org.pentaho.studio.render;

import java.util.ArrayList;
import java.util.List;

/** A rendered, display-ready table: what both the PDF and CSV writers consume. */
public class TableData {
  public enum RowKind { DATA, GROUP, TOTAL }

  public static class Row {
    public final RowKind kind;
    public final List<String> cells;
    public final List<Object> raw; // numbers for CSV, may contain nulls

    public Row( RowKind kind, List<String> cells, List<Object> raw ) {
      this.kind = kind;
      this.cells = cells;
      this.raw = raw;
    }
  }

  public String title = "";
  public String subtitle = "";
  public final List<String> headers = new ArrayList<>();
  /** true for numeric columns (right-aligned). */
  public final List<Boolean> numeric = new ArrayList<>();
  public final List<Row> rows = new ArrayList<>();
  public boolean truncated;
  public byte[] chartPng;

  public void addRow( RowKind kind, List<String> cells, List<Object> raw ) {
    rows.add( new Row( kind, cells, raw ) );
  }
}
