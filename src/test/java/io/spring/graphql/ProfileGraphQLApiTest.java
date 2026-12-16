package io.spring.graphql;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.restassured.path.json.JsonPath;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

// Covers ProfileDatafetcher (profile query), RelationMutation (followUser/unfollowUser) and the
// Profile.articles/favorites/feed connections in ArticleDatafetcher, per schema.graphqls.
public class ProfileGraphQLApiTest extends GraphQLApiTestBase {
  // message of the first/last guard in ArticleDatafetcher (not an unboxing crash further down)
  private static final String PAGING_GUARD =
      "first \u548c last \u5fc5\u987b\u53ea\u5b58\u5728\u4e00\u4e2a";

  private static final String FOLLOW =
      "mutation($u: String!) { followUser(username: $u) { profile { username following } } }";
  private static final String UNFOLLOW =
      "mutation($u: String!) { unfollowUser(username: $u) { profile { username following } } }";
  private static final String PROFILE =
      "query($u: String!) { profile(username: $u) { profile { username bio image following } } }";

  @Test
  public void profile_query_returns_public_profile() {
    TestUser user = register("prof");

    JsonPath res = graphql(PROFILE, Map.of("u", user.username), null);

    assertEquals(user.username, res.getString("data.profile.profile.username"));
    assertFalse(res.getBoolean("data.profile.profile.following"));
  }

  @Test
  public void profile_query_for_unknown_user_returns_error() {
    JsonPath res = graphql(PROFILE, Map.of("u", "ghost" + UUID.randomUUID()), null);

    assertNull(res.get("data.profile"));
    assertFalse(res.getList("errors").isEmpty());
  }

  @Test
  public void follow_and_unfollow_toggle_following_flag() {
    TestUser fan = register("fan");
    TestUser idol = register("idol");

    JsonPath follow = graphql(FOLLOW, Map.of("u", idol.username), fan.token);
    assertEquals(idol.username, follow.getString("data.followUser.profile.username"));
    assertTrue(follow.getBoolean("data.followUser.profile.following"));
    assertTrue(
        graphql(PROFILE, Map.of("u", idol.username), fan.token)
            .getBoolean("data.profile.profile.following"));
    assertFalse(
        graphql(PROFILE, Map.of("u", idol.username), null)
            .getBoolean("data.profile.profile.following"));

    JsonPath unfollow = graphql(UNFOLLOW, Map.of("u", idol.username), fan.token);
    assertFalse(unfollow.getBoolean("data.unfollowUser.profile.following"));
    assertFalse(
        graphql(PROFILE, Map.of("u", idol.username), fan.token)
            .getBoolean("data.profile.profile.following"));
  }

  @Test
  public void follow_requires_login() {
    TestUser idol = register("idol");

    JsonPath res = graphql(FOLLOW, Map.of("u", idol.username), null);

    assertNull(res.get("data.followUser"));
    assertFalse(res.getList("errors").isEmpty());
  }

  @Test
  public void follow_unknown_user_returns_error() {
    TestUser fan = register("fan");

    JsonPath res = graphql(FOLLOW, Map.of("u", "ghost" + UUID.randomUUID()), fan.token);

    assertFalse(res.getList("errors").isEmpty());
  }

  @Test
  public void unfollow_without_existing_relation_returns_error() {
    TestUser fan = register("fan");
    TestUser idol = register("idol");

    JsonPath res = graphql(UNFOLLOW, Map.of("u", idol.username), fan.token);

    assertNull(res.get("data.unfollowUser"));
    assertFalse(res.getList("errors").isEmpty());
  }

  @Test
  public void profile_exposes_authored_favorited_and_feed_articles() {
    TestUser writer = register("writer");
    TestUser reader = register("reader");
    String own = createArticle(writer.token, "Own words " + writer.username);
    String liked = createArticle(reader.token, "Reader post " + reader.username);
    String notLiked = createArticle(reader.token, "Reader other post " + reader.username);
    graphql(
        "mutation($s: String!) { favoriteArticle(slug: $s) { article { slug } } }",
        Map.of("s", liked),
        writer.token);
    graphql(FOLLOW, Map.of("u", reader.username), writer.token);

    String connections =
        "query($u: String!, $first: Int, $last: Int) { profile(username: $u) { profile {"
            + " articles(first: $first, last: $last) { edges { node { slug } } pageInfo { hasNextPage } }"
            + " favorites(first: $first, last: $last) { edges { node { slug favorited } } }"
            + " feed(first: $first, last: $last) { edges { node { slug } } } } } }";

    JsonPath forward =
        graphql(connections, Map.of("u", writer.username, "first", 10), writer.token);
    assertEquals(List.of(own), forward.getList("data.profile.profile.articles.edges.node.slug"));
    assertFalse(forward.getBoolean("data.profile.profile.articles.pageInfo.hasNextPage"));
    assertEquals(List.of(liked), forward.getList("data.profile.profile.favorites.edges.node.slug"));
    assertTrue(forward.getBoolean("data.profile.profile.favorites.edges[0].node.favorited"));
    assertEquals(
        Set.of(liked, notLiked),
        new HashSet<>(forward.getList("data.profile.profile.feed.edges.node.slug")));

    JsonPath backward = graphql(connections, Map.of("u", writer.username, "last", 10), null);
    assertEquals(List.of(own), backward.getList("data.profile.profile.articles.edges.node.slug"));
    assertEquals(
        List.of(liked), backward.getList("data.profile.profile.favorites.edges.node.slug"));
    assertEquals(
        Set.of(liked, notLiked),
        new HashSet<>(backward.getList("data.profile.profile.feed.edges.node.slug")));
  }

  @Test
  public void profile_connections_require_first_or_last() {
    TestUser writer = register("writer");
    String query =
        "query($u: String!) { profile(username: $u) { profile { username"
            + " articles { edges { cursor } } favorites { edges { cursor } }"
            + " feed { edges { cursor } } } } }";

    JsonPath res = graphql(query, Map.of("u", writer.username), null);

    assertEquals(writer.username, res.getString("data.profile.profile.username"));
    List<String> messages = res.getList("errors.message");
    assertEquals(3, messages.size());
    messages.forEach(m -> assertTrue(m.contains(PAGING_GUARD)));
  }
}
