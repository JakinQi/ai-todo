-- Apply once to an existing database. Does not modify task statuses or assignments.
CREATE TABLE group_task_dependencies (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    group_id BIGINT NOT NULL,
    task_id BIGINT NOT NULL,
    prerequisite_task_id BIGINT NOT NULL,
    reason VARCHAR(200) NOT NULL DEFAULT '',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_group_task_dependency UNIQUE (task_id, prerequisite_task_id),
    CONSTRAINT chk_group_task_dependency_self CHECK (task_id <> prerequisite_task_id),
    CONSTRAINT fk_group_task_dependency_group FOREIGN KEY (group_id) REFERENCES task_groups(id) ON DELETE CASCADE,
    CONSTRAINT fk_group_task_dependency_task FOREIGN KEY (task_id) REFERENCES group_tasks(id) ON DELETE CASCADE,
    CONSTRAINT fk_group_task_dependency_prerequisite FOREIGN KEY (prerequisite_task_id) REFERENCES group_tasks(id) ON DELETE CASCADE,
    INDEX idx_group_task_dependency_group (group_id),
    INDEX idx_group_task_dependency_prerequisite (prerequisite_task_id)
);
