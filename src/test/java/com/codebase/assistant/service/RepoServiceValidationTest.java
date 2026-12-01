package com.codebase.assistant.service;

import com.codebase.assistant.dto.AskRequest;
import com.codebase.assistant.dto.CreateRepoRequest;
import com.codebase.assistant.repository.RepoRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class RepoServiceValidationTest {

    private final RepoRepository repoRepository = mock(RepoRepository.class);
    private final RepoService service = new RepoService(repoRepository, "http://localhost:1");

    @ParameterizedTest
    @ValueSource(strings = {
            "file:///etc/passwd",
            "http://github.com/pallets/itsdangerous",
            "git@github.com:pallets/itsdangerous.git",
            "https://gitlab.com/pallets/itsdangerous",
            "https://github.com.evil.example/pallets/itsdangerous",
            "https://github.com/pallets",
            "https://github.com/pallets/itsdangerous/tree/main",
            "https://github.com/pallets/its dangerous"
    })
    void rejectsNonGithubUrls(String gitUrl) {
        assertThatThrownBy(() -> service.createRepo(new CreateRepoRequest(gitUrl)))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("400");
        verifyNoInteractions(repoRepository);
    }

    @Test
    void rejectsMissingUrl() {
        assertThatThrownBy(() -> service.createRepo(new CreateRepoRequest(null)))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("400");
        verifyNoInteractions(repoRepository);
    }

    @Test
    void rejectsBlankQuestion() {
        assertThatThrownBy(() -> service.askResponses(UUID.randomUUID(), new AskRequest("   ")))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("400");
        verifyNoInteractions(repoRepository);
    }

    @Test
    void rejectsTooLongQuestion() {
        String longQuestion = "a".repeat(1001);
        assertThatThrownBy(() -> service.askResponses(UUID.randomUUID(), new AskRequest(longQuestion)))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("400");
        verifyNoInteractions(repoRepository);
    }
}
