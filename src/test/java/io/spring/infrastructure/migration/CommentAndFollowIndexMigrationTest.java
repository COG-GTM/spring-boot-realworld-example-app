package io.spring.infrastructure.migration;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;

import io.spring.application.CursorPageParameter;
import io.spring.application.CursorPager.Direction;
import io.spring.core.user.FollowRelation;
import io.spring.infrastructure.DbTestBase;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.session.SqlSessionFactory;
import org.joda.time.DateTime;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

public class CommentAndFollowIndexMigrationTest extends DbTestBase {
  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private SqlSessionFactory sqlSessionFactory;

  private static final String INDEX_MIGRATION = "R__add_comment_and_follow_indexes.sql";

  @Test
  public void should_record_repeatable_index_migration_as_successful() {
    Boolean success =
        jdbcTemplate.queryForObject(
            "select success from flyway_schema_history where script = ? and version is null",
            Boolean.class,
            INDEX_MIGRATION);
    Assertions.assertEquals(Boolean.TRUE, success);
  }

  @Test
  public void should_rerun_index_migration_without_error() {
    ResourceDatabasePopulator populator =
        new ResourceDatabasePopulator(new ClassPathResource("db/migration/" + INDEX_MIGRATION));
    populator.execute(jdbcTemplate.getDataSource());
    populator.execute(jdbcTemplate.getDataSource());

    assertThat(indexNames("comments"), hasItem("idx_comments_article_id"));
    assertThat(indexNames("follows"), hasItem("idx_follows_user_id_follow_id"));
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
        mappedQueryPlan(
            "io.spring.infrastructure.mybatis.readservice.CommentReadService.findByArticleId",
            params("articleId", "123")),
        containsString("idx_comments_article_id (article_id=?)"));
  }

  @Test
  public void should_use_comment_index_when_paging_comments_by_article() {
    assertThat(
        mappedQueryPlan(
            "io.spring.infrastructure.mybatis.readservice.CommentReadService.findByArticleIdWithCursor",
            params(
                "articleId",
                "123",
                "page",
                new CursorPageParameter<>(new DateTime(), 20, Direction.NEXT))),
        containsString("idx_comments_article_id (article_id=?)"));
  }

  @Test
  public void should_use_follow_index_when_batch_checking_followed_authors() {
    assertThat(
        mappedQueryPlan(
            "io.spring.infrastructure.mybatis.readservice.UserRelationshipQueryService.followingAuthors",
            params("userId", "a", "ids", Arrays.asList("b", "c"))),
        containsString("idx_follows_user_id_follow_id (user_id=? AND follow_id=?)"));
  }

  @Test
  public void should_use_follow_index_when_checking_relationship() {
    assertThat(
        mappedQueryPlan(
            "io.spring.infrastructure.mybatis.readservice.UserRelationshipQueryService.isUserFollowing",
            params("userId", "a", "anotherUserId", "b")),
        containsString("idx_follows_user_id_follow_id (user_id=? AND follow_id=?)"));
  }

  @Test
  public void should_use_follow_index_when_listing_followed_users() {
    assertThat(
        mappedQueryPlan(
            "io.spring.infrastructure.mybatis.readservice.UserRelationshipQueryService.followedUsers",
            params("userId", "a")),
        containsString("idx_follows_user_id_follow_id (user_id=?)"));
  }

  @Test
  public void should_use_follow_index_when_finding_relationship() {
    assertThat(
        mappedQueryPlan(
            "io.spring.infrastructure.mybatis.mapper.UserMapper.findRelation",
            params("userId", "a", "targetId", "b")),
        containsString("idx_follows_user_id_follow_id (user_id=? AND follow_id=?)"));
  }

  @Test
  public void should_use_follow_index_when_deleting_relationship() {
    assertThat(
        mappedQueryPlan(
            "io.spring.infrastructure.mybatis.mapper.UserMapper.deleteRelation",
            params("followRelation", new FollowRelation("a", "b"))),
        containsString("idx_follows_user_id_follow_id (user_id=? AND follow_id=?)"));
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

  private Map<String, Object> params(Object... keyValues) {
    Map<String, Object> params = new HashMap<>();
    for (int i = 0; i < keyValues.length; i += 2) {
      params.put((String) keyValues[i], keyValues[i + 1]);
    }
    return params;
  }

  private String mappedQueryPlan(String statementId, Map<String, Object> params) {
    BoundSql boundSql =
        sqlSessionFactory.getConfiguration().getMappedStatement(statementId).getBoundSql(params);
    Object[] args = Collections.nCopies(boundSql.getParameterMappings().size(), "x").toArray();
    return String.join(
        "\n",
        jdbcTemplate.query(
            "explain query plan " + boundSql.getSql(), (rs, i) -> rs.getString("detail"), args));
  }
}
