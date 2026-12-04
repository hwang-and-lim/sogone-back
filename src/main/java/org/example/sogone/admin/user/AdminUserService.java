package org.example.sogone.admin.user;

import java.util.List;
import java.util.Set;

import org.example.sogone.admin.audit.AuditAction;
import org.example.sogone.admin.audit.AuditLogger;
import org.example.sogone.admin.sanction.SanctionRepository;
import org.example.sogone.admin.user.AdminUserDtos.RoleResponse;
import org.example.sogone.admin.user.AdminUserDtos.UserDetail;
import org.example.sogone.admin.user.AdminUserDtos.UserRow;
import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.global.common.PageResponse;
import org.example.sogone.user.entity.type.Role;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

/** 운영자 사용자 검색·상세·권한 변경·강제 로그아웃 (API 문서 16-4, 16-6) */
@Service
@RequiredArgsConstructor
public class AdminUserService {
	static final Set<String> STATUSES = Set.of("ACTIVE", "RESTRICTED", "DELETED");

	private final AdminUserRepository adminUserRepository;
	private final SanctionRepository sanctionRepository;
	private final AuditLogger auditLogger;

	@Transactional(readOnly = true)
	public PageResponse<UserRow> search(String q, String status, int page, int size) {
		if (page < 0 || size < 1 || status != null && !STATUSES.contains(status)) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		String query = q == null || q.isBlank() ? null : q.strip();
		int pageSize = Math.min(size, PageResponse.MAX_SIZE);
		List<UserRow> rows = adminUserRepository.search(query, status, pageSize, (long)page * pageSize);
		return PageResponse.of(rows, page, pageSize, adminUserRepository.count(query, status));
	}

	@Transactional(readOnly = true)
	public UserDetail detail(Long userId) {
		UserRow user = adminUserRepository.find(userId)
			.orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
		return new UserDetail(user, adminUserRepository.findProviders(userId), adminUserRepository.findStats(userId),
			adminUserRepository.findReceivedReports(userId), sanctionRepository.findHistory(userId),
			adminUserRepository.countActiveSessions(userId),
			adminUserRepository.findRestrictedUntil(userId).orElse(null));
	}

	/** 나 자신은 바꿀 수 없음. 바뀐 권한은 다음 토큰 발급(로그인·재발급)부터 반영 */
	@Transactional
	public RoleResponse changeRole(Long adminId, Long userId, Role role) {
		if (adminId.equals(userId)) {
			throw new BusinessException(ErrorCode.CANNOT_CHANGE_OWN_ROLE);
		}
		String before = adminUserRepository.lockRole(userId)
			.orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
		adminUserRepository.updateRole(userId, role.name());
		auditLogger.record(adminId, AuditAction.ROLE_CHANGE, "USER", userId, AuditLogger.values("role", before),
			AuditLogger.values("role", role.name()), null);
		return new RoleResponse(userId, role);
	}

	/** 모든 세션 삭제 (access token은 만료까지 최대 30분 더 쓸 수 있음) */
	@Transactional
	public void forceLogout(Long adminId, Long userId) {
		if (!adminUserRepository.exists(userId)) {
			throw new BusinessException(ErrorCode.USER_NOT_FOUND);
		}
		int deleted = sanctionRepository.deleteSessions(userId);
		auditLogger.record(adminId, AuditAction.FORCE_LOGOUT, "USER", userId,
			AuditLogger.values("sessions", deleted), AuditLogger.values("sessions", 0), null);
	}
}
