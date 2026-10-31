-- Apply once to an existing pre-lifecycle database. No business records are deleted.
ALTER TABLE task_groups
    ADD COLUMN creator_id BIGINT NULL,
    ADD COLUMN status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    ADD COLUMN archived_at DATETIME NULL;
UPDATE task_groups SET creator_id = owner_id;
ALTER TABLE task_groups
    MODIFY COLUMN creator_id BIGINT NOT NULL,
    ADD CONSTRAINT fk_task_groups_creator FOREIGN KEY (creator_id) REFERENCES users(id);

ALTER TABLE task_group_members
    ADD COLUMN status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    ADD COLUMN membership_version BIGINT NOT NULL DEFAULT 1,
    ADD COLUMN left_at DATETIME NULL;

-- Older code deleted membership rows on departure. Recover evidence of past
-- membership without granting access. Exact join/leave timestamps are unknown.
INSERT INTO task_group_members (group_id, user_id, role, status, membership_version, joined_at)
SELECT history.group_id, history.user_id, 'MEMBER', 'LEFT', 1, g.created_at
FROM (
    SELECT group_id, creator_id AS user_id FROM group_tasks
    UNION SELECT group_id, assignee_id FROM group_tasks WHERE assignee_id IS NOT NULL
    UNION SELECT t.group_id, s.creator_id FROM group_task_steps s JOIN group_tasks t ON t.id = s.group_task_id
    UNION SELECT t.group_id, s.assignee_id FROM group_task_steps s JOIN group_tasks t ON t.id = s.group_task_id
        WHERE s.assignee_id IS NOT NULL
    UNION SELECT group_id, invitee_id FROM task_group_invitations WHERE status = 'ACCEPTED'
) history
JOIN task_groups g ON g.id = history.group_id
JOIN users u ON u.id = history.user_id
LEFT JOIN task_group_members m ON m.group_id = history.group_id AND m.user_id = history.user_id
WHERE m.id IS NULL;

ALTER TABLE task_group_invitations
    ADD COLUMN recovery_snapshot VARCHAR(64) NULL,
    ADD COLUMN recovery_task_ids TEXT NULL,
    ADD COLUMN recovery_step_ids TEXT NULL,
    ADD COLUMN invitee_membership_version BIGINT NULL;

-- Old invitations for former members have no manager-approved recovery choices.
UPDATE task_group_invitations i
JOIN task_group_members m ON m.group_id = i.group_id AND m.user_id = i.invitee_id
SET i.status = 'CANCELLED', i.handled_at = CURRENT_TIMESTAMP
WHERE i.status = 'PENDING' AND m.status <> 'ACTIVE';

CREATE TABLE group_rejoin_requests (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    group_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    handled_by BIGINT DEFAULT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    handled_at DATETIME DEFAULT NULL,
    INDEX idx_rejoin_group_status (group_id, status),
    INDEX idx_rejoin_user (user_id, id),
    FOREIGN KEY (group_id) REFERENCES task_groups(id),
    FOREIGN KEY (user_id) REFERENCES users(id),
    FOREIGN KEY (handled_by) REFERENCES users(id)
);

CREATE TABLE group_ownership_transfers (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    group_id BIGINT NOT NULL,
    from_user_id BIGINT NOT NULL,
    to_user_id BIGINT NOT NULL,
    to_membership_version BIGINT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    handled_at DATETIME DEFAULT NULL,
    INDEX idx_transfer_group_status (group_id, status),
    INDEX idx_transfer_recipient (to_user_id, id),
    INDEX idx_transfer_sender (from_user_id, id),
    FOREIGN KEY (group_id) REFERENCES task_groups(id),
    FOREIGN KEY (from_user_id) REFERENCES users(id),
    FOREIGN KEY (to_user_id) REFERENCES users(id)
);

CREATE TABLE group_notifications (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    group_id BIGINT NOT NULL,
    type VARCHAR(50) NOT NULL,
    resource_id BIGINT DEFAULT NULL,
    message VARCHAR(500) NOT NULL,
    payload TEXT NOT NULL,
    read_at DATETIME DEFAULT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_notification_user_id (user_id, id),
    FOREIGN KEY (user_id) REFERENCES users(id),
    FOREIGN KEY (group_id) REFERENCES task_groups(id)
);
