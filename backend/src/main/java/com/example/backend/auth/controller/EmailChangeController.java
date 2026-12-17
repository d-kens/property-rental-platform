package com.example.backend.auth.controller;

import com.example.backend.auth.dto.ChangeEmailRequest;
import com.example.backend.auth.dto.ConfirmEmailChangeRequest;
import com.example.backend.auth.dto.EmailSentResponse;
import com.example.backend.auth.dto.PendingEmailChangeResponse;
import com.example.backend.auth.dto.UndoEmailChangeRequest;
import com.example.backend.auth.dto.UndoEmailChangeResponse;
import com.example.backend.auth.service.EmailChangeService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class EmailChangeController {

    private final EmailChangeService emailChangeService;

    @GetMapping("/change-email")
    public PendingEmailChangeResponse pendingChange(@AuthenticationPrincipal Jwt jwt) {
        return emailChangeService.pendingChange(Long.valueOf(jwt.getSubject()));
    }

    @PostMapping("/change-email")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public EmailSentResponse changeEmail(
            @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ChangeEmailRequest request) {
        Long userId = Long.valueOf(jwt.getSubject());
        return new EmailSentResponse(emailChangeService.requestChange(userId, request).toSeconds());
    }

    @PostMapping("/confirm-email-change")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void confirmEmailChange(@Valid @RequestBody ConfirmEmailChangeRequest request) {
        emailChangeService.confirmChange(request.token());
    }

    @PostMapping("/undo-email-change")
    public UndoEmailChangeResponse undoEmailChange(@Valid @RequestBody UndoEmailChangeRequest request) {
        return new UndoEmailChangeResponse(emailChangeService.undoChange(request.token()));
    }
}
