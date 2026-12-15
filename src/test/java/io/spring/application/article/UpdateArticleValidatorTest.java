package io.spring.application.article;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.spring.core.article.Article;
import io.spring.core.article.ArticleRepository;
import java.util.Arrays;
import java.util.Optional;
import javax.validation.ConstraintValidatorContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Answers;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
public class UpdateArticleValidatorTest {
  @Mock private ArticleRepository articleRepository;

  @Mock(answer = Answers.RETURNS_DEEP_STUBS)
  private ConstraintValidatorContext context;

  @InjectMocks private UpdateArticleValidator validator;

  private final Article target =
      new Article("Blog post", "desc", "body", Arrays.asList(), "user-id");

  @Test
  public void should_skip_lookup_when_title_is_null() {
    assertTrue(validator.isValid(command(null), context));
    verifyNoInteractions(articleRepository, context);
  }

  @Test
  public void should_skip_lookup_when_title_is_empty() {
    assertTrue(validator.isValid(command(""), context));
    verifyNoInteractions(articleRepository, context);
  }

  @Test
  public void should_accept_title_whose_slug_is_unused() {
    when(articleRepository.findBySlug("brand-new-title")).thenReturn(Optional.empty());

    assertTrue(validator.isValid(command("Brand New Title"), context));
    verify(context, never()).disableDefaultConstraintViolation();
  }

  @Test
  public void should_accept_title_whose_slug_belongs_to_target_article() {
    when(articleRepository.findBySlug(target.getSlug())).thenReturn(Optional.of(target));

    assertTrue(validator.isValid(command("BLOG POST"), context));
    verify(context, never()).disableDefaultConstraintViolation();
  }

  @Test
  public void should_reject_title_whose_slug_belongs_to_another_article_on_title_node() {
    Article other = new Article("Other title", "desc", "body", Arrays.asList(), "user-id");
    when(articleRepository.findBySlug(anyString())).thenReturn(Optional.of(other));
    when(context.getDefaultConstraintMessageTemplate()).thenReturn("article name exists");

    assertFalse(validator.isValid(command("Other title"), context));
    verify(articleRepository).findBySlug("other-title");
    verify(context).disableDefaultConstraintViolation();
    verify(context).buildConstraintViolationWithTemplate("article name exists");
    verify(context.buildConstraintViolationWithTemplate("article name exists"))
        .addPropertyNode("title");
    verify(
            context
                .buildConstraintViolationWithTemplate("article name exists")
                .addPropertyNode("title"))
        .addConstraintViolation();
  }

  private UpdateArticleCommand command(String title) {
    return new UpdateArticleCommand(target, new UpdateArticleParam(title, "", ""));
  }
}
