package com.codebase.assistant.service;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.OptionalLong;

/** Asks the public GitHub API how big a repo is, before we clone it. No token: 60 calls/hour per server IP. */
@Component
public class GithubClient {

    @JsonIgnoreProperties(ignoreUnknown = true)
    record RepoInfo(long size) {
    }

    private final RestClient restClient;

    public GithubClient() {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(5));
        requestFactory.setReadTimeout(Duration.ofSeconds(5));
        this.restClient = RestClient.builder()
                .baseUrl("https://api.github.com")
                .requestFactory(requestFactory)
                .defaultHeader("Accept", "application/vnd.github+json")
                .defaultHeader("User-Agent", "rag-assistant")
                .build();
    }

    /**
     * Repo size in KB as GitHub reports it, or empty when the repo does not exist or is private (404).
     * Throws {@link org.springframework.web.client.RestClientException} when GitHub cannot be reached
     * or answers with another error (for example its own rate limit).
     */
    public OptionalLong repoSizeKb(String owner, String repo) {
        try {
            RepoInfo info = restClient.get()
                    .uri("/repos/{owner}/{repo}", owner, repo)
                    .retrieve()
                    .body(RepoInfo.class);
            return info == null ? OptionalLong.empty() : OptionalLong.of(info.size());
        } catch (HttpClientErrorException.NotFound e) {
            return OptionalLong.empty();
        }
    }
}
