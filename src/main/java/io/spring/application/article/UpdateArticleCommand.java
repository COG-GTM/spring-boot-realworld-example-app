package io.spring.application.article;

import io.spring.Util;
import io.spring.core.article.Article;
import io.spring.core.article.ArticleRepository;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import javax.validation.Constraint;
import javax.validation.ConstraintValidator;
import javax.validation.ConstraintValidatorContext;
import javax.validation.Payload;
import javax.validation.Valid;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.beans.factory.annotation.Autowired;

@Getter
@AllArgsConstructor
@UpdateArticleConstraint
public class UpdateArticleCommand {
  private Article targetArticle;
  @Valid private UpdateArticleParam param;
}

@Constraint(validatedBy = UpdateArticleValidator.class)
@Retention(RetentionPolicy.RUNTIME)
@interface UpdateArticleConstraint {
  String message() default "article name exists";

  Class<?>[] groups() default {};

  Class<? extends Payload>[] payload() default {};
}

class UpdateArticleValidator
    implements ConstraintValidator<UpdateArticleConstraint, UpdateArticleCommand> {

  @Autowired private ArticleRepository articleRepository;

  @Override
  public boolean isValid(UpdateArticleCommand command, ConstraintValidatorContext context) {
    String title = command.getParam().getTitle();
    if (Util.isEmpty(title)) {
      return true;
    }

    boolean slugIsAvailable =
        articleRepository
            .findBySlug(Article.toSlug(title))
            .map(command.getTargetArticle()::equals)
            .orElse(true);
    if (!slugIsAvailable) {
      context.disableDefaultConstraintViolation();
      context
          .buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
          .addPropertyNode("title")
          .addConstraintViolation();
    }
    return slugIsAvailable;
  }
}
