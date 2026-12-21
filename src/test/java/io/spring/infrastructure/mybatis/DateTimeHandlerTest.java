package io.spring.infrastructure.mybatis;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import org.joda.time.DateTime;
import org.joda.time.DateTimeZone;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class DateTimeHandlerTest {
  private Connection connection;
  private DateTimeHandler handler;

  @BeforeEach
  public void setUp() throws Exception {
    connection = DriverManager.getConnection("jdbc:sqlite::memory:");
    try (Statement statement = connection.createStatement()) {
      statement.execute("create table times (id integer primary key, created_at TIMESTAMP)");
    }
    handler = new DateTimeHandler();
  }

  @AfterEach
  public void tearDown() throws Exception {
    connection.close();
  }

  @Test
  public void should_round_trip_date_time_by_column_name_and_index() throws Exception {
    DateTime time = new DateTime(2026, 12, 21, 15, 30, 45, 123, DateTimeZone.forOffsetHours(8));
    insert(1, time);

    try (PreparedStatement ps =
            connection.prepareStatement("select created_at from times where id = 1");
        ResultSet rs = ps.executeQuery()) {
      Assertions.assertTrue(rs.next());
      Assertions.assertEquals(time.getMillis(), handler.getResult(rs, "created_at").getMillis());
      Assertions.assertEquals(time.getMillis(), handler.getResult(rs, 1).getMillis());
    }
  }

  @Test
  public void should_round_trip_null() throws Exception {
    insert(2, null);

    try (PreparedStatement ps =
            connection.prepareStatement("select created_at from times where id = 2");
        ResultSet rs = ps.executeQuery()) {
      Assertions.assertTrue(rs.next());
      Assertions.assertNull(handler.getResult(rs, "created_at"));
      Assertions.assertNull(handler.getResult(rs, 1));
    }
  }

  @Test
  public void should_keep_chronological_order_in_sql_comparisons() throws Exception {
    DateTime earlier = new DateTime(2026, 1, 1, 0, 0, DateTimeZone.UTC);
    insert(1, earlier.plusDays(1));
    insert(2, earlier);

    try (PreparedStatement ps =
        connection.prepareStatement("select id from times where created_at < ?")) {
      handler.setParameter(ps, 1, earlier.plusHours(1), null);
      try (ResultSet rs = ps.executeQuery()) {
        Assertions.assertTrue(rs.next());
        Assertions.assertEquals(2, rs.getInt(1));
        Assertions.assertFalse(rs.next());
      }
    }
  }

  @Test
  public void should_read_and_compare_timestamps_stored_as_epoch_millis() throws Exception {
    DateTime time = new DateTime(2026, 12, 21, 15, 30, 45, 123, DateTimeZone.UTC);
    try (Statement statement = connection.createStatement()) {
      statement.execute("insert into times (id, created_at) values (1, " + time.getMillis() + ")");
    }
    insert(2, time.plusMillis(1));

    try (PreparedStatement ps =
            connection.prepareStatement("select typeof(created_at) from times where id = 2");
        ResultSet rs = ps.executeQuery()) {
      Assertions.assertTrue(rs.next());
      Assertions.assertEquals("integer", rs.getString(1));
    }

    try (PreparedStatement ps =
        connection.prepareStatement("select id, created_at from times where created_at < ?")) {
      handler.setParameter(ps, 1, time.plusMillis(1), null);
      try (ResultSet rs = ps.executeQuery()) {
        Assertions.assertTrue(rs.next());
        Assertions.assertEquals(1, rs.getInt("id"));
        Assertions.assertEquals(time.getMillis(), handler.getResult(rs, "created_at").getMillis());
        Assertions.assertFalse(rs.next());
      }
    }
  }

  private void insert(int id, DateTime time) throws Exception {
    try (PreparedStatement ps =
        connection.prepareStatement("insert into times (id, created_at) values (?, ?)")) {
      ps.setInt(1, id);
      handler.setParameter(ps, 2, time, null);
      ps.executeUpdate();
    }
  }
}
