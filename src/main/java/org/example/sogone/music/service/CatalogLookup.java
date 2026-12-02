package org.example.sogone.music.service;

/**
 * DB 조회 결과 + 그 데이터가 완전한지.
 * - complete = true : 상세 조회로 저장된 데이터 → 그대로 응답
 * - complete = false: 다른 조회에 딸려 일부만 저장된 데이터 → Apple에서 보충.
 *                     Apple이 장애면 이 데이터를 partial 응답으로 쓴다
 */
public record CatalogLookup<T>(T response, boolean complete) {
}
