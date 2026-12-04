package io.spring.application.data;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import lombok.Getter;

@Getter
public class ArticleDataList {
  @JsonProperty("articles")
  @JsonIgnoreProperties("body")
  private final List<ArticleData> articleDatas;

  @JsonProperty("articlesCount")
  private final int count;

  public ArticleDataList(List<ArticleData> articleDatas, int count) {

    this.articleDatas = articleDatas;
    this.count = count;
  }
}
