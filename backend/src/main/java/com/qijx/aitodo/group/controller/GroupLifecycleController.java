package com.qijx.aitodo.group.controller;

import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import com.qijx.aitodo.group.dto.*;
import com.qijx.aitodo.group.entity.*;
import com.qijx.aitodo.group.service.*;

@RestController
@RequestMapping("/api")
public class GroupLifecycleController {
    private final GroupService groups;
    private final GroupRejoinService rejoins;
    private final GroupLifecycleService lifecycle;
    private final GroupNotificationService notifications;

    public GroupLifecycleController(GroupService groups, GroupRejoinService rejoins,
            GroupLifecycleService lifecycle, GroupNotificationService notifications) {
        this.groups = groups;
        this.rejoins = rejoins;
        this.lifecycle = lifecycle;
        this.notifications = notifications;
    }

    @GetMapping("/groups/archived")
    public List<GroupResponse> archived(@AuthenticationPrincipal Long userId) {
        return groups.listArchivedGroups(userId);
    }

    @GetMapping("/groups/former")
    public List<GroupFormerResponse> former(@AuthenticationPrincipal Long userId) {
        return groups.listFormerGroups(userId);
    }

    @GetMapping("/groups/{groupId}/members/{memberUserId}/departure-preview")
    public GroupWorkloadResponse departurePreview(@AuthenticationPrincipal Long userId,
            @PathVariable Long groupId, @PathVariable Long memberUserId) {
        return groups.previewDeparture(userId, groupId, memberUserId);
    }

    @DeleteMapping("/groups/{groupId}/members/{memberUserId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeMember(@AuthenticationPrincipal Long userId,
            @PathVariable Long groupId, @PathVariable Long memberUserId) {
        groups.removeMember(userId, groupId, memberUserId);
    }

    @PostMapping("/groups/{groupId}/rejoin-requests")
    @ResponseStatus(HttpStatus.CREATED)
    public GroupRejoinRequest apply(@AuthenticationPrincipal Long userId, @PathVariable Long groupId) {
        return rejoins.apply(userId, groupId);
    }

    @GetMapping("/group-rejoin-requests/me")
    public List<GroupRejoinRequest> myRejoins(@AuthenticationPrincipal Long userId) {
        return rejoins.listMine(userId);
    }

    @GetMapping("/groups/{groupId}/rejoin-requests")
    public List<GroupRejoinRequest> pendingRejoins(@AuthenticationPrincipal Long userId, @PathVariable Long groupId) {
        return rejoins.listPending(userId, groupId);
    }

    @GetMapping("/groups/{groupId}/former-members")
    public List<GroupFormerMemberResponse> formerMembers(@AuthenticationPrincipal Long userId,
            @PathVariable Long groupId) {
        return rejoins.listFormerMembers(userId, groupId);
    }

    @GetMapping("/groups/{groupId}/members/{memberUserId}/recovery-candidates")
    public GroupWorkloadResponse recoveryCandidates(@AuthenticationPrincipal Long userId,
            @PathVariable Long groupId, @PathVariable Long memberUserId) {
        return rejoins.candidates(userId, groupId, memberUserId);
    }

    @PostMapping("/groups/{groupId}/rejoin-requests/{requestId}/approve")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void approveRejoin(@AuthenticationPrincipal Long userId, @PathVariable Long groupId,
            @PathVariable Long requestId, @Valid @RequestBody GroupRecoveryRequest request) {
        rejoins.approve(userId, groupId, requestId, request);
    }

    @PostMapping("/groups/{groupId}/rejoin-requests/{requestId}/reject")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void rejectRejoin(@AuthenticationPrincipal Long userId,
            @PathVariable Long groupId, @PathVariable Long requestId) {
        rejoins.reject(userId, groupId, requestId);
    }

    @PostMapping("/groups/{groupId}/ownership-transfers")
    @ResponseStatus(HttpStatus.CREATED)
    public GroupOwnershipTransfer proposeTransfer(@AuthenticationPrincipal Long userId,
            @PathVariable Long groupId, @Valid @RequestBody GroupTransferRequest request) {
        return lifecycle.proposeTransfer(userId, groupId, request.recipientId());
    }

    @GetMapping("/group-ownership-transfers/me")
    public List<GroupOwnershipTransfer> myTransfers(@AuthenticationPrincipal Long userId) {
        return lifecycle.listMyTransfers(userId);
    }

    @PostMapping("/group-ownership-transfers/{transferId}/accept")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void acceptTransfer(@AuthenticationPrincipal Long userId, @PathVariable Long transferId) {
        lifecycle.acceptTransfer(userId, transferId);
    }

    @PostMapping("/group-ownership-transfers/{transferId}/reject")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void rejectTransfer(@AuthenticationPrincipal Long userId, @PathVariable Long transferId) {
        lifecycle.rejectTransfer(userId, transferId);
    }

    @PostMapping("/groups/{groupId}/archive")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void archive(@AuthenticationPrincipal Long userId, @PathVariable Long groupId) {
        lifecycle.archive(userId, groupId);
    }

    @GetMapping("/group-notifications")
    public List<GroupNotification> notifications(@AuthenticationPrincipal Long userId,
            @RequestParam(defaultValue = "0") @Min(0) long beforeId) {
        return notifications.list(userId, beforeId);
    }

    @PatchMapping("/group-notifications/{notificationId}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markRead(@AuthenticationPrincipal Long userId, @PathVariable Long notificationId) {
        notifications.markRead(userId, notificationId);
    }
}
