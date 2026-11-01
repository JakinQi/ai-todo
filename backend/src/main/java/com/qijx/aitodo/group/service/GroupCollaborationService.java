package com.qijx.aitodo.group.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.qijx.aitodo.group.dto.*;
import com.qijx.aitodo.group.mapper.GroupTaskMapper;

@Service
public class GroupCollaborationService {
    private final GroupTaskMapper tasks;

    public GroupCollaborationService(GroupTaskMapper tasks) {
        this.tasks = tasks;
    }

    public CollaborationPageResponse listMine(Long userId, long page, long size) {
        if (page < 1 || size < 1 || size > 50) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "页码至少为1，每页数量为1到50");
        }
        Page<CollaborationItemResponse> result = tasks.selectMyCollaborations(new Page<>(page, size), userId);
        return new CollaborationPageResponse(result.getRecords(), result.getCurrent(), result.getSize(),
            result.getTotal(), result.getPages());
    }
}
