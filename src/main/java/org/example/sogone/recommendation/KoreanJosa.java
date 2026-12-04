package org.example.sogone.recommendation;

/** 받침에 따라 조사 고르기 (예: 「파란 소음」과 / 「바다」와) */
public final class KoreanJosa {
	private KoreanJosa() {
	}

	/** 마지막 글자가 한글이 아니면 받침 있는 쪽(withFinal)을 쓴다 */
	public static String pick(String word, String withFinal, String withoutFinal) {
		if (word == null || word.isEmpty()) {
			return withFinal;
		}
		char last = word.charAt(word.length() - 1);
		if (last < 0xAC00 || last > 0xD7A3) {
			return withFinal;
		}
		return (last - 0xAC00) % 28 == 0 ? withoutFinal : withFinal;
	}
}
