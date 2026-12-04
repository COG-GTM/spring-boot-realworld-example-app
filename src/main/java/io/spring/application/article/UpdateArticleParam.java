package io.spring.application.article;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonRootName;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
@JsonRootName("article")
public class UpdateArticleParam {
  private String title = "";
  private String body = "";
  private String description = "";
  private List<String> tagList;
  @JsonIgnore private boolean tagListPresent;

  public UpdateArticleParam(String title, String body, String description) {
    this.title = title;
    this.body = body;
    this.description = description;
  }

  public void setTagList(List<String> tagList) {
    this.tagList = tagList;
    this.tagListPresent = true;
  }
}
