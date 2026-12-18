package com.example.backend_clean_ops.controller;

import com.example.backend_clean_ops.entity.*;
import com.example.backend_clean_ops.enums.UserRole;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"spring.flyway.enabled=false","spring.docker.compose.enabled=false"})
@Transactional
class ProfileIntegrationTest {
    @Autowired WebApplicationContext context;
    @Autowired EntityManager em;
    @Autowired PasswordEncoder passwords;
    MockMvc mvc;
    User manager, cleaner;
    Tenant tenant;
    static final String BUSINESS = """
        {"name":"New Co","contactName":"Kim","contactEmail":"kim@example.org","addressLine1":"1 Road",
         "city":"London","postcode":"N1","country":"UK","tenantId":"ignored","subscriptionPlan":"premium"}
        """;

    @BeforeEach void setup() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        tenant = Tenant.builder().name("Company").contactName("Alex").contactEmail("alex@example.org")
                .addressLine1("High Street").city("London").postcode("SW1A 1AA").build();
        em.persist(tenant);
        manager = account(UserRole.MANAGER);
        cleaner = account(UserRole.CLEANER);
    }

    User account(UserRole role) {
        User u = User.builder().tenant(tenant).role(role).firstName("Alex").lastName("Lee")
                .email(role+"@example.org").passwordHash(passwords.encode("old-password")).build();
        em.persist(u);
        return u;
    }

    @Test void managerUpdatesOwnDetailsOnly() throws Exception {
        var auth = user(manager.getId().toString());
        var id = tenant.getId();
        mvc.perform(put("/api/profile").with(auth).with(csrf()).contentType("application/json").content("""
            {"id":"%s","role":"CLEANER","firstName":"Kim","lastName":"Smith","email":"kim@example.org"}
            """.formatted(cleaner.getId()))).andExpect(status().isOk()).andExpect(jsonPath("$.id").doesNotExist());
        mvc.perform(put("/api/profile/business").with(auth).with(csrf()).contentType("application/json")
                .content(BUSINESS)).andExpect(status().isOk());
        em.flush();
        em.clear();
        mvc.perform(get("/api/profile/business").with(auth)).andExpect(jsonPath("$.name").value("New Co"));
        assertThat(em.find(Tenant.class,id).getSubscriptionPlan()).isEqualTo("starter");
        assertThat(em.find(User.class,cleaner.getId()).getFirstName()).isEqualTo("Alex");
        assertThat(em.find(User.class,manager.getId()).getRole()).isEqualTo(UserRole.MANAGER);
        assertThat(em.find(User.class,manager.getId()).getFirstName()).isEqualTo("Kim");
    }

    @Test void cleanerCannotAccessBusiness() throws Exception {
        var auth = user(cleaner.getId().toString());
        mvc.perform(get("/api/profile/business").with(auth)).andExpect(status().isForbidden());
        mvc.perform(put("/api/profile/business").with(auth).with(csrf()).contentType("application/json")
                .content(BUSINESS)).andExpect(status().isForbidden());
    }

    @ParameterizedTest @EnumSource(UserRole.class)
    void passwordRequiresCurrentPassword(UserRole role) throws Exception {
        User u = role == UserRole.MANAGER ? manager : cleaner;
        String body = """
            {"currentPassword":"%s","newPassword":"new-long-password"}
            """;
        var auth = user(u.getId().toString());
        mvc.perform(put("/api/profile/password").with(auth).with(csrf()).contentType("application/json")
                .content(body.formatted("wrong"))).andExpect(status().isForbidden());
        assertThat(passwords.matches("old-password",u.getPasswordHash())).isTrue();
        mvc.perform(put("/api/profile/password").with(auth).with(csrf()).contentType("application/json")
                .content(body.formatted("old-password"))).andExpect(status().isNoContent());
        em.flush();
        em.clear();
        assertThat(passwords.matches("new-long-password",em.find(User.class,u.getId()).getPasswordHash())).isTrue();
    }
}
