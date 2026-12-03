package org.example.sogone.community.dto;

/** 첨부 하나. trackAppleId·albumAppleId 중 하나만 보낸다 (서비스에서 확인) */
public record AttachmentRequest(String trackAppleId, String albumAppleId) {
}
