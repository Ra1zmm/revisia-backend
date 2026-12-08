package com.revisia.gateway;

import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.QueryMapping;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;

import com.revisia.auth.AuthUser;

/** GraphQL endpoint: query { dashboard(quizId: ID!) { ... } }, restricted to the owning teacher. */
@Controller
public class DashboardController {

    private final DashboardService service;

    public DashboardController(DashboardService service) {
        this.service = service;
    }

    @QueryMapping
    @PreAuthorize("hasRole('ENSEIGNANT')")
    public Dashboard dashboard(@Argument Long quizId) {
        return service.forQuiz(quizId, AuthUser.current().id());
    }
}
