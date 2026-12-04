package io.spring.core.article;

import static java.util.stream.Collectors.toList;

import io.spring.Util;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Predicate;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.joda.time.DateTime;

@Getter
@NoArgsConstructor
@EqualsAndHashCode(of = {"id"})
public class Article {
  private String userId;
  private String id;
  private String slug;
  private String title;
  private String description;
  private String body;
  private List<Tag> tags;
  private DateTime createdAt;
  private DateTime updatedAt;

  public Article(
      String title, String description, String body, List<String> tagList, String userId) {
    this(title, description, body, tagList, userId, new DateTime());
  }

  public Article(
      String title,
      String description,
      String body,
      List<String> tagList,
      String userId,
      DateTime createdAt) {
    this.id = UUID.randomUUID().toString();
    this.slug = toSlug(title);
    this.title = title;
    this.description = description;
    this.body = body;
    this.tags =
        (tagList == null ? new LinkedHashSet<String>() : new LinkedHashSet<>(tagList))
            .stream().filter(Objects::nonNull).map(Tag::new).collect(toList());
    this.userId = userId;
    this.createdAt = createdAt;
    this.updatedAt = createdAt;
  }

  public void ensureUniqueSlug(Predicate<String> slugTaken) {
    if (slugTaken.test(slug)) {
      slug = slug + "-" + id.substring(0, 8);
    }
  }

  public void update(String title, String description, String body, List<String> tagList) {
    if (tagList != null) {
      this.tags =
          new LinkedHashSet<>(tagList)
              .stream().filter(Objects::nonNull).map(Tag::new).collect(toList());
      this.updatedAt = new DateTime();
    }
    if (!Util.isEmpty(title) && !title.equals(this.title)) {
      this.title = title;
      this.slug = toSlug(title);
      this.updatedAt = new DateTime();
    }
    if (!Util.isEmpty(description)) {
      this.description = description;
      this.updatedAt = new DateTime();
    }
    if (!Util.isEmpty(body)) {
      this.body = body;
      this.updatedAt = new DateTime();
    }
  }

  public static String toSlug(String title) {
    return title.toLowerCase().replaceAll("[\\&|[\\uFE30-\\uFFA0]|\\’|\\”|\\s\\?\\,\\.]+", "-");
  }
}
