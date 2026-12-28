package com.classsync.imports;

/** Row numbers match a spreadsheet: the header is row 1. The column is null when the whole row is the problem. */
public record RowError(int row, String column, String message) {}
