package io.spring.core.article;

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;

import java.util.Arrays;
import org.joda.time.DateTime;
import org.junit.jupiter.api.Test;

public class ArticleTest {

  @Test
  public void should_get_right_slug() {
    Article article = new Article("a new   title", "desc", "body", Arrays.asList("java"), "123");
    assertThat(article.getSlug(), is("a-new-title"));
  }

  @Test
  public void should_get_right_slug_with_number_in_title() {
    Article article = new Article("a new title 2", "desc", "body", Arrays.asList("java"), "123");
    assertThat(article.getSlug(), is("a-new-title-2"));
  }

  @Test
  public void should_get_lower_case_slug() {
    Article article = new Article("A NEW TITLE", "desc", "body", Arrays.asList("java"), "123");
    assertThat(article.getSlug(), is("a-new-title"));
  }

  @Test
  public void should_handle_other_language() {
    Article article = new Article("中文：标题", "desc", "body", Arrays.asList("java"), "123");
    assertThat(article.getSlug(), is("中文-标题"));
  }

  @Test
  public void should_handle_commas() {
    Article article = new Article("what?the.hell,w", "desc", "body", Arrays.asList("java"), "123");
    assertThat(article.getSlug(), is("what-the-hell-w"));
  }

  @Test
  public void should_default_to_empty_tag_list() {
    Article article = new Article("title", "desc", "body", null, "123");
    assertThat(article.getTags().size(), is(0));
  }

  @Test
  public void should_suffix_slug_when_taken() {
    Article article = new Article("a title", "desc", "body", Arrays.asList("java"), "123");
    article.ensureUniqueSlug(slug -> slug.equals("a-title"));
    assertThat(article.getSlug(), is("a-title-" + article.getId().substring(0, 8)));
  }

  @Test
  public void should_replace_tags_on_update() {
    Article article = new Article("title", "desc", "body", Arrays.asList("java"), "123");
    article.update("", "", "", Arrays.asList("go", null, "go", "rust"));
    assertThat(article.getTags().size(), is(2));
    assertThat(article.getTags().get(0).getName(), is("go"));
  }

  @Test
  public void should_keep_slug_when_not_taken() {
    Article article = new Article("a title", "desc", "body", Arrays.asList("java"), "123");
    article.ensureUniqueSlug(slug -> false);
    assertThat(article.getSlug(), is("a-title"));
  }

  @Test
  public void should_keep_tags_and_updated_at_when_update_without_tag_list() {
    DateTime createdAt = new DateTime().minusDays(1);
    Article article =
        new Article("title", "desc", "body", Arrays.asList("java", "spring"), "123", createdAt);
    article.update("", "", "", null);
    assertThat(article.getTags().size(), is(2));
    assertThat(article.getUpdatedAt(), is(createdAt));
  }

  @Test
  public void should_clear_tags_and_bump_updated_at_when_update_with_empty_tag_list() {
    DateTime createdAt = new DateTime().minusDays(1);
    Article article = new Article("title", "desc", "body", Arrays.asList("java"), "123", createdAt);
    article.update("", "", "", Arrays.asList());
    assertThat(article.getTags().size(), is(0));
    assertThat(article.getUpdatedAt().isAfter(createdAt), is(true));
  }

  @Test
  public void should_preserve_tag_insertion_order() {
    Article article =
        new Article("title", "desc", "body", Arrays.asList("b", "a", "b", "c"), "123");
    assertThat(article.getTags().get(0).getName(), is("b"));
    assertThat(article.getTags().get(1).getName(), is("a"));
    assertThat(article.getTags().get(2).getName(), is("c"));
  }
}
