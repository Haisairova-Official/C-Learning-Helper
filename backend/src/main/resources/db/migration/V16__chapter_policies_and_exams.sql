ALTER TABLE teaching_chapter ADD COLUMN scoring_json TEXT NULL;
UPDATE teaching_chapter SET scoring_json=(SELECT policy_json FROM chapter_scoring WHERE id=1);

CREATE TABLE scoring_preset (
    id VARCHAR(36) PRIMARY KEY,
    name VARCHAR(100) NOT NULL UNIQUE,
    policy_json TEXT NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE teaching_exam (
    assignment_id VARCHAR(36) PRIMARY KEY,
    mode VARCHAR(16) NOT NULL,
    duration_minutes INT NULL,
    FOREIGN KEY (assignment_id) REFERENCES assignment(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE exam_attempt (
    assignment_id VARCHAR(36) NOT NULL,
    student_id VARCHAR(36) NOT NULL,
    started_at DATETIME(6) NOT NULL,
    deadline DATETIME(6) NOT NULL,
    handed_in_at DATETIME(6) NULL,
    PRIMARY KEY (assignment_id,student_id),
    FOREIGN KEY (assignment_id) REFERENCES teaching_exam(assignment_id),
    FOREIGN KEY (student_id) REFERENCES app_user(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
