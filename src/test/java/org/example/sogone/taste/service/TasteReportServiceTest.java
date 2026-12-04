package org.example.sogone.taste.service;

import static org.assertj.core.api.Assertions.*;

import java.util.List;

import org.example.sogone.taste.dto.TasteReportResponse.Tendency;
import org.junit.jupiter.api.Test;

class TasteReportServiceTest {

	@Test
	void 성향은_전체_평균과_별_0점3_넘게_차이날_때만() {
		assertThat(TasteReportService.tendency(8.0, 7.0)).isEqualTo(Tendency.GENEROUS);
		assertThat(TasteReportService.tendency(6.0, 7.0)).isEqualTo(Tendency.STRICT);
		assertThat(TasteReportService.tendency(7.5, 7.0)).isEqualTo(Tendency.BALANCED);
		assertThat(TasteReportService.tendency(7.5, null)).isEqualTo(Tendency.BALANCED);
	}

	@Test
	void 한줄_요약은_태그_장르가_없으면_성향만() {
		assertThat(TasteReportService.keyword(List.of(), List.of(), Tendency.STRICT)).isEqualTo("깐깐한 평론가");
	}
}
