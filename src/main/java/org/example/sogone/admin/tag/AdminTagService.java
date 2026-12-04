package org.example.sogone.admin.tag;

import java.util.List;

import org.example.sogone.admin.audit.AuditAction;
import org.example.sogone.admin.audit.AuditLogger;
import org.example.sogone.admin.tag.AdminTagDtos.Candidate;
import org.example.sogone.admin.tag.AdminTagDtos.MergeSuggestion;
import org.example.sogone.admin.tag.AdminTagDtos.PromoteRequest;
import org.example.sogone.admin.tag.AdminTagDtos.TagRow;
import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.global.common.PageResponse;
import org.example.sogone.notification.dto.NotificationType;
import org.example.sogone.notification.dto.TargetType;
import org.example.sogone.notification.service.NotificationService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

/** 운영자 태그 관리 (API 문서 16-7) */
@Service
@RequiredArgsConstructor
public class AdminTagService {
	private final AdminTagRepository adminTagRepository;
	private final AuditLogger auditLogger;
	private final NotificationService notificationService;

	@Transactional(readOnly = true)
	public PageResponse<Candidate> candidates(int page, int size) {
		int pageSize = pageSize(page, size);
		return PageResponse.of(adminTagRepository.findCandidates(pageSize, (long)page * pageSize), page, pageSize,
			adminTagRepository.countCandidates());
	}

	@Transactional(readOnly = true)
	public List<MergeSuggestion> mergeSuggestions() {
		return adminTagRepository.findMergeSuggestions();
	}

	@Transactional(readOnly = true)
	public PageResponse<TagRow> search(String q, Boolean official, String status, int page, int size) {
		int pageSize = pageSize(page, size);
		if (status != null && !List.of("ACTIVE", "HIDDEN", "RETIRED").contains(status)) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		String query = q == null || q.isBlank() ? null : q.strip();
		return PageResponse.of(adminTagRepository.search(query, official, status, pageSize, (long)page * pageSize),
			page, pageSize, adminTagRepository.count(query, official, status));
	}

	/** 공식 승격 (이미 공식이면 분류·칩 노출만 바꿈). 처음 승격될 때만 만든 사람에게 알림 */
	@Transactional
	public void promote(Long adminId, Long tagId, PromoteRequest request) {
		TagRow before = lock(tagId);
		if (before.canonicalTag() != null) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);   // 묶인 태그는 대표 태그를 승격
		}
		boolean showInChips = request.showInChips() == null || request.showInChips();
		adminTagRepository.promote(tagId, request.category(), showInChips);
		auditLogger.record(adminId, AuditAction.TAG_PROMOTE, "TAG", tagId,
			AuditLogger.values("isOfficial", before.isOfficial(), "category", before.category(), "showInChips",
				before.showInChips()),
			AuditLogger.values("isOfficial", true, "category", request.category(), "showInChips", showInChips), null);
		if (!before.isOfficial()) {
			adminTagRepository.findCreator(tagId).ifPresent(creator -> notificationService.notifySystem(creator,
				NotificationType.TAG_PROMOTED, TargetType.TAG, tagId,
				"내가 만든 태그 '" + before.name() + "'이(가) 공식 태그가 됐어요."));
		}
	}

	/** 대표 태그로 묶기 (한 단계만). track_tags 기록은 그대로 둔다 */
	@Transactional
	public void merge(Long adminId, Long tagId, Long canonicalTagId) {
		if (tagId.equals(canonicalTagId)) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		// 두 태그를 id 순으로 잠가 교착을 피한다
		TagRow first = lock(Math.min(tagId, canonicalTagId));
		TagRow second = lock(Math.max(tagId, canonicalTagId));
		TagRow tag = first.tagId().equals(tagId) ? first : second;
		TagRow canonical = tag == first ? second : first;
		if (canonical.canonicalTag() != null || adminTagRepository.hasChildren(tagId)) {
			throw new BusinessException(ErrorCode.CHAINED_MERGE);
		}
		adminTagRepository.setCanonical(tagId, canonicalTagId);
		auditLogger.record(adminId, AuditAction.TAG_MERGE, "TAG", tagId,
			AuditLogger.values("canonicalTagId", tag.canonicalTag() == null ? null : tag.canonicalTag().id()),
			AuditLogger.values("canonicalTagId", canonicalTagId), null);
	}

	@Transactional
	public void unmerge(Long adminId, Long tagId) {
		TagRow tag = lock(tagId);
		if (tag.canonicalTag() == null) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		adminTagRepository.setCanonical(tagId, null);
		auditLogger.record(adminId, AuditAction.TAG_UNMERGE, "TAG", tagId,
			AuditLogger.values("canonicalTagId", tag.canonicalTag().id()), AuditLogger.values("canonicalTagId", null),
			null);
	}

	/** ACTIVE(복구) · HIDDEN(숨김) · RETIRED(공식 해제·은퇴) */
	@Transactional
	public void changeStatus(Long adminId, Long tagId, String status) {
		TagRow tag = lock(tagId);
		adminTagRepository.setStatus(tagId, status);
		auditLogger.record(adminId, AuditAction.TAG_HIDE, "TAG", tagId, AuditLogger.values("status", tag.status()),
			AuditLogger.values("status", status), null);
	}

	private TagRow lock(Long tagId) {
		return adminTagRepository.lock(tagId).orElseThrow(() -> new BusinessException(ErrorCode.TAG_NOT_FOUND));
	}

	private static int pageSize(int page, int size) {
		if (page < 0 || size < 1) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		return Math.min(size, PageResponse.MAX_SIZE);
	}
}
