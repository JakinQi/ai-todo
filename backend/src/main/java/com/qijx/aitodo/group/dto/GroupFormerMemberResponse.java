package com.qijx.aitodo.group.dto;

import java.time.LocalDateTime;

public record GroupFormerMemberResponse(Long userId, String username, String status, LocalDateTime leftAt) {}
