package com.teambaki.pulsegrid.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "sop_documents")
public class SopDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "doc_key", nullable = false, unique = true, length = 64)
    private String docKey;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(nullable = false, length = 80)
    private String category;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column(name = "chunk_count", nullable = false)
    private Integer chunkCount = 1;

    @Column(nullable = false, length = 32)
    private String status = "READY";

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public SopDocument() {}

    public SopDocument(String docKey, String title, String category, String content, Integer chunkCount, String status) {
        this.docKey = docKey;
        this.title = title;
        this.category = category;
        this.content = content;
        this.chunkCount = chunkCount;
        this.status = status;
        this.createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public String getDocKey() { return docKey; }
    public void setDocKey(String docKey) { this.docKey = docKey; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
    public Integer getChunkCount() { return chunkCount; }
    public void setChunkCount(Integer chunkCount) { this.chunkCount = chunkCount; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Instant getCreatedAt() { return createdAt; }
}
