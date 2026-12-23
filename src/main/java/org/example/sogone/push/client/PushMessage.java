package org.example.sogone.push.client;

import java.util.Map;

/** 기기 하나로 보낼 푸시 (data는 앱이 눌렀을 때 이동할 곳을 정하는 값) */
public record PushMessage(String token, String title, String body, Map<String, String> data) {
}
