package io.spring.infrastructure.migration;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;

import io.spring.infrastructure.DbTestBase;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

public class CommentAndFollowIndexMigrationTest extends DbTestBase {
  @Autowired private JdbcTemplate jdbcTemplate;

  @Test
  public void should_record_v3_migration_as_successful() {
    Boolean success =
        jdbcTemplate.queryForObject(
            "select success from flyway_schema_history where version = '3'", Boolean.class);
    Assertions.assertEquals(Boolean.TRUE, success);
  }

  @Test
  public void should_create_comments_article_id_index() {
    assertThat(indexNames("comments"), hasItem("idx_comments_article_id"));
    assertThat(indexColumns("idx_comments_article_id"), contains("article_id"));
  }

  @Test
  public void should_create_follows_user_id_follow_id_index() {
    assertThat(indexNames("follows"), hasItem("idx_follows_user_id_follow_id"));
    assertThat(indexColumns("idx_follows_user_id_follow_id"), contains("user_id", "follow_id"));
  }

  @Test
  public void should_use_comment_index_when_listing_comments_by_article() {
    assertThat(
        queryPlan("select C.id from comments C where C.article_id = '123'"),
        containsString("idx_comments_article_id"));
  }

  @Test
  public void should_use_follow_index_when_checking_relationship() {
    assertThat(
        queryPlan("select count(1) from follows where user_id = 'a' and follow_id = 'b'"),
        containsString("idx_follows_user_id_follow_id"));
  }

  @Test
  public void should_use_follow_index_when_listing_followed_users() {
    assertThat(
        queryPlan("select F.follow_id from follows F where F.user_id = 'a'"),
        containsString("idx_follows_user_id_follow_id"));
  }

  @Test
  public void should_use_follow_index_when_deleting_relationship() {
    assertThat(
        queryPlan("delete from follows where user_id = 'a' and follow_id = 'b'"),
        containsString("idx_follows_user_id_follow_id"));
  }

  @Test
  public void should_keep_allowing_duplicate_follow_rows() {
    jdbcTemplate.update("insert into follows(user_id, follow_id) values ('dup-a', 'dup-b')");
    jdbcTemplate.update("insert into follows(user_id, follow_id) values ('dup-a', 'dup-b')");
    Integer count =
        jdbcTemplate.queryForObject(
            "select count(1) from follows where user_id = 'dup-a' and follow_id = 'dup-b'",
            Integer.class);
    Assertions.assertEquals(2, count);
  }

  private List<String> indexNames(String table) {
    return jdbcTemplate.queryForList(
        "select name from sqlite_master where type = 'index' and tbl_name = ?",
        String.class,
        table);
  }

  private List<String> indexColumns(String index) {
    return jdbcTemplate.queryForList(
        "select name from pragma_index_info(?) order by seqno", String.class, index);
  }

  private String queryPlan(String sql) {
    return String.join(
        "\n", jdbcTemplate.query("explain query plan " + sql, (rs, i) -> rs.getString("detail")));
  }
}
