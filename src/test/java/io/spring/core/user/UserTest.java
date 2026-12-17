package io.spring.core.user;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// Covers User partial update and identity, and FollowRelation values (core/user/User.java,
// core/user/FollowRelation.java; RealWorld spec "Update User": every field optional).
public class UserTest {
  private User user;

  @BeforeEach
  public void setUp() {
    user = new User("a@example.com", "alice", "hash", "bio", "img");
  }

  @Test
  public void update_replaces_only_non_empty_fields() {
    user.update("new@example.com", "", null, "new bio", "");

    assertEquals("new@example.com", user.getEmail());
    assertEquals("alice", user.getUsername());
    assertEquals("hash", user.getPassword());
    assertEquals("new bio", user.getBio());
    assertEquals("img", user.getImage());
  }

  @Test
  public void update_with_all_fields_replaces_everything() {
    user.update("b@example.com", "bob", "hash2", "bio2", "img2");

    assertEquals("b@example.com", user.getEmail());
    assertEquals("bob", user.getUsername());
    assertEquals("hash2", user.getPassword());
    assertEquals("bio2", user.getBio());
    assertEquals("img2", user.getImage());
  }

  @Test
  public void users_are_equal_only_by_id() {
    User twin = new User("a@example.com", "alice", "hash", "bio", "img");
    assertNotEquals(user, twin);
    String id = user.getId();
    user.update("x@example.com", "x", "x", "x", "x");
    assertEquals(id, user.getId());
  }

  @Test
  public void follow_relation_is_a_value_of_follower_and_target() {
    FollowRelation relation = new FollowRelation("u1", "u2");
    assertEquals("u1", relation.getUserId());
    assertEquals("u2", relation.getTargetId());
    assertEquals(relation, new FollowRelation("u1", "u2"));
    assertNotEquals(relation, new FollowRelation("u2", "u1"));
  }
}
