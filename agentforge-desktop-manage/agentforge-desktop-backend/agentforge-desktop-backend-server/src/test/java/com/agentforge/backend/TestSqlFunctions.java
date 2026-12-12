package com.agentforge.backend;
/** MySQL date formatting shim for the H2 integration-test database only. */
public final class TestSqlFunctions {
 public static String dateFormat(java.sql.Timestamp value,String pattern){return value.toLocalDateTime().format(java.time.format.DateTimeFormatter.ofPattern(pattern.replace("%Y","yyyy").replace("%m","MM").replace("%d","dd").replace("%H","HH")));}
}
