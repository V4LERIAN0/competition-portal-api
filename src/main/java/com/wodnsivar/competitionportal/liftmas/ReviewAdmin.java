package com.wodnsivar.competitionportal.liftmas;

import com.wodnsivar.competitionportal.enums.UserRole;
import com.wodnsivar.competitionportal.user.entity.UserAccount;
import com.wodnsivar.competitionportal.user.repository.UserAccountRepository;
import javax.sql.DataSource;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
@Profile("review")
public record ReviewAdmin(UserAccountRepository users, PasswordEncoder encoder, DataSource database)
    implements CommandLineRunner {
  @Override
  public void run(String... args) throws Exception {
    try (var connection = database.getConnection()) {
      if (!connection.getMetaData().getURL().startsWith("jdbc:h2:"))
        throw new IllegalStateException("Local review requires an isolated H2 database.");
    }
    if (!users.existsByEmail("admin@liftmas.test")) {
      String password = System.getenv("LIFTMAS_REVIEW_PASSWORD");
      if (password == null || password.length() < 12)
        throw new IllegalStateException("Set LIFTMAS_REVIEW_PASSWORD (12 or more characters).");
      users.save(
          UserAccount.builder()
              .email("admin@liftmas.test")
              .role(UserRole.ADMIN)
              .enabled(true)
              .passwordHash(encoder.encode(password))
              .build());
    }
  }
}
