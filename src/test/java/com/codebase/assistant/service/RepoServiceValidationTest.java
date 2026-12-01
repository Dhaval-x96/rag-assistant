package com.codebase.assistant.service;

import com.codebase.assistant.dto.AskRequest;
import com.codebase.assistant.dto.CreateRepoRequest;
import com.codebase.assistant.repository.RepoRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.server.ResponseStatusException;

import java.util.OptionalLong;
import java.util.UUID;

import com.codebase.assistant.model.Repo;
import org.springframework.web.client.RestClientException;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class RepoServiceValidationTest {

    private static final String URL = "https://github.com/pallets/itsdangerous.git";

    private final RepoRepository repoRepository = mock(RepoRepository.class);
    private final GithubClient githubClient = mock(GithubClient.class);
    private final RepoService service = new RepoService(repoRepository, githubClient, "http://localhost:1");

    @Test
    void rejectsRepoOver500Mb() {
        when(githubClient.repoSizeKb("pallets", "itsdangerous")).thenReturn(OptionalLong.of(512001));

        assertThatThrownBy(() -> service.createRepo(new CreateRepoRequest(URL)))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("400")
                .hasMessageContaining("larger than 500 MB");
        verifyNoInteractions(repoRepository);
    }

    @Test
    void acceptsRepoAt500Mb() {
        when(githubClient.repoSizeKb("pallets", "itsdangerous")).thenReturn(OptionalLong.of(512000));
        when(repoRepository.save(any(Repo.class))).thenAnswer(call -> call.getArgument(0));

        service.createRepo(new CreateRepoRequest(URL));

        // Saved once as QUEUED; the indexer call to localhost:1 fails, so it is saved again as FAILED.
        verify(repoRepository, times(2)).save(any(Repo.class));
    }

    @Test
    void rejectsUnknownRepo() {
        when(githubClient.repoSizeKb("pallets", "itsdangerous")).thenReturn(OptionalLong.empty());

        assertThatThrownBy(() -> service.createRepo(new CreateRepoRequest(URL)))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("400")
                .hasMessageContaining("not found or private");
        verifyNoInteractions(repoRepository);
    }

    @Test
    void failsWhenGithubUnreachable() {
        when(githubClient.repoSizeKb("pallets", "itsdangerous")).thenThrow(new RestClientException("timeout"));

        assertThatThrownBy(() -> service.createRepo(new CreateRepoRequest(URL)))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("503")
                .hasMessageContaining("could not check repo size");
        verifyNoInteractions(repoRepository);
    }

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
