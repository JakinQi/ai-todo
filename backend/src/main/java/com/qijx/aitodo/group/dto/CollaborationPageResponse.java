package com.qijx.aitodo.group.dto;

import java.util.List;

public record CollaborationPageResponse(List<CollaborationItemResponse> records,
                                        long page, long size, long total, long pages) {}
