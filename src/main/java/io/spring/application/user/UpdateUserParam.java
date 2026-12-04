package io.spring.application.user;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonRootName;
import javax.validation.constraints.Email;
import javax.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@JsonRootName("user")
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UpdateUserParam {

  @Builder.Default
  @Email(message = "is invalid")
  private String email = "";

  @Builder.Default
  @Pattern(regexp = "^$|[\\s\\S]{8,}", message = "is too short (minimum is 8 characters)")
  @Pattern(regexp = "^$|[\\s\\S]*\\S[\\s\\S]*", message = "can't be blank")
  private String password = "";

  @Builder.Default private String username = "";
  @Builder.Default private String bio = "";
  @Builder.Default private String image = "";

  @JsonIgnore private boolean emailPresent;
  @JsonIgnore private boolean passwordPresent;
  @JsonIgnore private boolean usernamePresent;
  @JsonIgnore private boolean bioPresent;
  @JsonIgnore private boolean imagePresent;

  public void setEmail(String email) {
    this.email = email;
    this.emailPresent = true;
  }

  public void setPassword(String password) {
    this.password = password;
    this.passwordPresent = true;
  }

  public void setUsername(String username) {
    this.username = username;
    this.usernamePresent = true;
  }

  public void setBio(String bio) {
    this.bio = bio;
    this.bioPresent = true;
  }

  public void setImage(String image) {
    this.image = image;
    this.imagePresent = true;
  }
}
