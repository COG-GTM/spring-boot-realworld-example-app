package io.spring.graphql;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import io.spring.application.CommentQueryService;
import io.spring.application.ProfileQueryService;
import io.spring.application.article.ArticleCommandService;
import io.spring.application.data.CommentData;
import io.spring.application.data.ProfileData;
import io.spring.core.article.Article;
import io.spring.core.article.ArticleRepository;
import io.spring.core.comment.Comment;
import io.spring.core.comment.CommentCreatedEvent;
import io.spring.core.comment.CommentRepository;
import io.spring.core.favorite.ArticleFavorite;
import io.spring.core.favorite.ArticleFavoriteRepository;
import io.spring.core.favorite.ArticleFavoritedEvent;
import io.spring.core.user.FollowRelation;
import io.spring.core.user.User;
import io.spring.core.user.UserFollowedEvent;
import io.spring.core.user.UserRepository;
import java.util.Arrays;
import java.util.Optional;
import org.joda.time.DateTime;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

public class NotificationEventMutationTest {
  private User user;
  private Article article;
  private ArticleRepository articleRepository;
  private ApplicationEventPublisher eventPublisher;

  @BeforeEach
  public void setUp() {
    user = new User("john@jacob.com", "johnjacob", "123", "", "");
    SecurityContextHolder.getContext()
        .setAuthentication(new UsernamePasswordAuthenticationToken(user, null));
    article = new Article("title", "desc", "body", Arrays.asList("java"), "author-id");
    articleRepository = mock(ArticleRepository.class);
    eventPublisher = mock(ApplicationEventPublisher.class);
    when(articleRepository.findBySlug(eq(article.getSlug()))).thenReturn(Optional.of(article));
  }

  @AfterEach
  public void tearDown() {
    SecurityContextHolder.clearContext();
  }

  @Test
  public void should_publish_favorited_event_on_first_favorite() {
    ArticleFavoriteRepository favoriteRepository = mock(ArticleFavoriteRepository.class);
    ArticleMutation mutation =
        new ArticleMutation(
            mock(ArticleCommandService.class),
            favoriteRepository,
            articleRepository,
            eventPublisher);

    mutation.favoriteArticle(article.getSlug());

    InOrder order = inOrder(favoriteRepository, eventPublisher);
    order.verify(favoriteRepository).save(new ArticleFavorite(article.getId(), user.getId()));
    order
        .verify(eventPublisher)
        .publishEvent(new ArticleFavoritedEvent(article.getId(), user.getId()));
    verifyNoMoreInteractions(eventPublisher);
  }

  @Test
  public void should_not_publish_favorited_event_when_already_favorited() {
    ArticleFavoriteRepository favoriteRepository = mock(ArticleFavoriteRepository.class);
    when(favoriteRepository.find(eq(article.getId()), eq(user.getId())))
        .thenReturn(Optional.of(new ArticleFavorite(article.getId(), user.getId())));
    ArticleMutation mutation =
        new ArticleMutation(
            mock(ArticleCommandService.class),
            favoriteRepository,
            articleRepository,
            eventPublisher);

    mutation.favoriteArticle(article.getSlug());

    verify(eventPublisher, never()).publishEvent(any(Object.class));
  }

  @Test
  public void should_publish_comment_created_event_on_add_comment() {
    CommentRepository commentRepository = mock(CommentRepository.class);
    CommentQueryService commentQueryService = mock(CommentQueryService.class);
    when(commentQueryService.findById(any(), eq(user)))
        .thenReturn(
            Optional.of(
                new CommentData(
                    "comment-id",
                    "body",
                    article.getId(),
                    new DateTime(),
                    new DateTime(),
                    new ProfileData(user.getId(), user.getUsername(), "", "", false))));
    CommentMutation mutation =
        new CommentMutation(
            articleRepository, commentRepository, commentQueryService, eventPublisher);

    mutation.createComment(article.getSlug(), "body");

    ArgumentCaptor<Comment> commentCaptor = ArgumentCaptor.forClass(Comment.class);
    InOrder order = inOrder(commentRepository, eventPublisher);
    order.verify(commentRepository).save(commentCaptor.capture());
    order
        .verify(eventPublisher)
        .publishEvent(
            new CommentCreatedEvent(
                commentCaptor.getValue().getId(), article.getId(), user.getId()));
    verifyNoMoreInteractions(eventPublisher);
  }

  @Test
  public void should_publish_followed_event_on_first_follow() {
    User target = new User("target@test.com", "target", "123", "", "");
    UserRepository userRepository = mock(UserRepository.class);
    ProfileQueryService profileQueryService = mock(ProfileQueryService.class);
    when(userRepository.findByUsername(eq(target.getUsername()))).thenReturn(Optional.of(target));
    when(profileQueryService.findByUsername(eq(target.getUsername()), eq(user)))
        .thenReturn(
            Optional.of(new ProfileData(target.getId(), target.getUsername(), "", "", true)));
    RelationMutation mutation =
        new RelationMutation(userRepository, profileQueryService, eventPublisher);

    mutation.follow(target.getUsername());

    InOrder order = inOrder(userRepository, eventPublisher);
    order.verify(userRepository).saveRelation(new FollowRelation(user.getId(), target.getId()));
    order.verify(eventPublisher).publishEvent(new UserFollowedEvent(user.getId(), target.getId()));
    verifyNoMoreInteractions(eventPublisher);
  }

  @Test
  public void should_not_publish_followed_event_when_already_following() {
    User target = new User("target@test.com", "target", "123", "", "");
    UserRepository userRepository = mock(UserRepository.class);
    ProfileQueryService profileQueryService = mock(ProfileQueryService.class);
    when(userRepository.findByUsername(eq(target.getUsername()))).thenReturn(Optional.of(target));
    when(userRepository.findRelation(eq(user.getId()), eq(target.getId())))
        .thenReturn(Optional.of(new FollowRelation(user.getId(), target.getId())));
    when(profileQueryService.findByUsername(eq(target.getUsername()), eq(user)))
        .thenReturn(
            Optional.of(new ProfileData(target.getId(), target.getUsername(), "", "", true)));
    RelationMutation mutation =
        new RelationMutation(userRepository, profileQueryService, eventPublisher);

    mutation.follow(target.getUsername());

    verify(eventPublisher, never()).publishEvent(any(Object.class));
  }
}
