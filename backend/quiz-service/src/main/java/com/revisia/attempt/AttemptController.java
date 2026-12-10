package com.revisia.attempt;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.revisia.attempt.AttemptService.AttemptResult;
import com.revisia.attempt.AttemptService.AttemptSummary;
import com.revisia.auth.AuthUser;
import com.revisia.common.ApiException;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/attempts")
public class AttemptController {

    private final AttemptService service;

    public AttemptController(AttemptService service) {
        this.service = service;
    }

    /** Réservé aux étudiants (SecurityConfig). */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AttemptResult submit(@Valid @RequestBody AttemptRequest request) {
        return service.submit(AuthUser.current().id(), request);
    }

    @GetMapping("/student/{id}")
    public List<AttemptSummary> forStudent(@PathVariable Long id) {
        if (!id.equals(AuthUser.current().id())) {
            throw ApiException.forbidden("Vous ne pouvez consulter que vos propres tentatives");
        }
        return service.forStudent(id);
    }
}
