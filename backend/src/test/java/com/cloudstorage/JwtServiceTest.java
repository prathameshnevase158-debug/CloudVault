package com.cloudstorage;

import static org.assertj.core.api.Assertions.assertThat;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class JwtServiceTest {
  @Test void issuesAndParsesUserIdentity() {
    JwtService service = new JwtService();
    service.secret = "test-secret-that-is-long-enough-for-hs256-signing";
    service.ttl = 60_000;
    User user = new User(); user.id = UUID.randomUUID(); user.email = "user@example.test";
    assertThat(service.parse(service.issue(user))).isEqualTo(user.id);
  }
}
