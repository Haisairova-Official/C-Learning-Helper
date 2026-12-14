CREATE TABLE teaching_chapter (
    id VARCHAR(36) PRIMARY KEY,
    owner_id VARCHAR(36) NOT NULL,
    title VARCHAR(200) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    FOREIGN KEY (owner_id) REFERENCES app_user(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE chapter_dimension (
    id VARCHAR(36) PRIMARY KEY,
    chapter_id VARCHAR(36) NOT NULL,
    title VARCHAR(150) NOT NULL,
    position INT NOT NULL,
    UNIQUE (chapter_id,position),
    UNIQUE (chapter_id,title),
    FOREIGN KEY (chapter_id) REFERENCES teaching_chapter(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE chapter_problem (
    problem_version_id VARCHAR(36) PRIMARY KEY,
    problem_id VARCHAR(36) NOT NULL,
    dimension_id VARCHAR(36) NOT NULL,
    FOREIGN KEY (problem_version_id) REFERENCES problem_version(id),
    FOREIGN KEY (problem_id) REFERENCES problem(id),
    FOREIGN KEY (dimension_id) REFERENCES chapter_dimension(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE chapter_generation (
    id VARCHAR(36) PRIMARY KEY,
    chapter_id VARCHAR(36) NOT NULL,
    dimension_id VARCHAR(36) NOT NULL,
    library_id VARCHAR(36) NOT NULL,
    language VARCHAR(16) NOT NULL,
    owner_id VARCHAR(36) NOT NULL,
    status VARCHAR(16) NOT NULL,
    problem_id VARCHAR(36) NULL,
    candidate_json MEDIUMTEXT NULL,
    message VARCHAR(500) NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    KEY ix_chapter_generation_recent (chapter_id,created_at),
    FOREIGN KEY (chapter_id) REFERENCES teaching_chapter(id),
    FOREIGN KEY (dimension_id) REFERENCES chapter_dimension(id),
    FOREIGN KEY (library_id) REFERENCES problem_library(id),
    FOREIGN KEY (owner_id) REFERENCES app_user(id),
    FOREIGN KEY (problem_id) REFERENCES problem(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE chapter_scoring (
    id SMALLINT NOT NULL PRIMARY KEY,
    policy_json TEXT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
INSERT INTO chapter_scoring(id) VALUES(1);

CREATE TABLE practice_state (
    student_id VARCHAR(36) NOT NULL,
    problem_id VARCHAR(36) NOT NULL,
    first_at DATETIME(6) NULL,
    session_at DATETIME(6) NULL,
    last_at DATETIME(6) NULL,
    ended_at DATETIME(6) NULL,
    total_active_ms BIGINT NOT NULL DEFAULT 0,
    total_elapsed_ms BIGINT NOT NULL DEFAULT 0,
    session_active_ms BIGINT NOT NULL DEFAULT 0,
    tabs_json TEXT NULL,
    pending_clock_json TEXT NULL,
    ordinary_uses INT NOT NULL DEFAULT 0,
    help_used BOOLEAN NOT NULL DEFAULT FALSE,
    PRIMARY KEY(student_id,problem_id),
    FOREIGN KEY (student_id) REFERENCES app_user(id),
    FOREIGN KEY (problem_id) REFERENCES problem(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

ALTER TABLE ai_analysis ADD COLUMN delivered BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE submission
    ADD COLUMN practice_ms BIGINT NULL,
    ADD COLUMN practice_guidance INT NULL,
    ADD COLUMN practice_help BOOLEAN NULL;
