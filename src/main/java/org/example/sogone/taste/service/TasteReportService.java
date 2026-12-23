package org.example.sogone.taste.service;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;

import org.example.sogone.taste.dto.TasteReportResponse;
import org.example.sogone.taste.dto.TasteReportResponse.Level;
import org.example.sogone.taste.dto.TasteReportResponse.Tendency;
import org.example.sogone.taste.repository.TasteReportQuery;
import org.example.sogone.taste.repository.TasteReportQuery.Counted;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

/** 취향 리포트: 저장하지 않고 요청할 때 계산 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TasteReportService {
	static final int BASIC_MIN = 30;
	static final int DETAILED_MIN = 100;
	static final int TOP = 5;
	/** 화면값(★) 0.3 = 점수 0.6 */
	static final double TENDENCY_GAP = 0.6;

	private final TasteReportQuery query;

	public TasteReportResponse report(Long userId) {
		int count = query.countRatings(userId);
		Level level = count >= DETAILED_MIN ? Level.DETAILED : count >= BASIC_MIN ? Level.BASIC : Level.LOCKED;
		TasteReportResponse.NextLevel next = switch (level) {
			case LOCKED -> new TasteReportResponse.NextLevel(Level.BASIC, BASIC_MIN, BASIC_MIN - count);
			case BASIC -> new TasteReportResponse.NextLevel(Level.DETAILED, DETAILED_MIN, DETAILED_MIN - count);
			case DETAILED -> null;
		};
		if (level == Level.LOCKED) {
			return new TasteReportResponse(level, count, next, null, null, null, null, null, null, Instant.now());
		}

		int[] histogram = query.histogram(userId);
		double myAverage = average(histogram);
		Tendency tendency = tendency(myAverage, query.globalAverage());
		TasteReportResponse.ScoreDistribution distribution = new TasteReportResponse.ScoreDistribution(
			Arrays.stream(histogram).boxed().toList(), Math.round(myAverage / 2 * 10) / 10.0, tendency);
		List<TasteReportResponse.GenreRatio> genres = query.genres(userId, TOP).stream()
			.map(g -> new TasteReportResponse.GenreRatio(g.item(), ratio(g.count(), count))).toList();
		List<TasteReportResponse.ArtistStat> artists = query.artists(userId, TOP);
		if (level == Level.BASIC) {
			return new TasteReportResponse(level, count, next, distribution, genres, null, null, artists, null,
				Instant.now());
		}

		List<Counted<Integer>> decadeCounts = query.decades(userId);
		int dated = decadeCounts.stream().mapToInt(Counted::count).sum();
		List<TasteReportResponse.DecadeRatio> decades = decadeCounts.stream()
			.map(d -> new TasteReportResponse.DecadeRatio(d.item(), ratio(d.count(), dated))).toList();
		List<TasteReportResponse.TagCount> tags = query.tags(userId, TOP).stream()
			.map(t -> new TasteReportResponse.TagCount(t.item(), t.count())).toList();
		return new TasteReportResponse(level, count, null, distribution, genres, decades, tags, artists,
			keyword(tags, genres, tendency), Instant.now());
	}

	static Tendency tendency(double myAverage, Double globalAverage) {
		if (globalAverage == null || Math.abs(myAverage - globalAverage) <= TENDENCY_GAP) {
			return Tendency.BALANCED;
		}
		return myAverage > globalAverage ? Tendency.GENEROUS : Tendency.STRICT;
	}

	/** 한 줄 요약: "{가장 많이 단 태그} {가장 많이 평가한 장르} {별점 성향}" (없는 부분은 뺌) */
	static String keyword(List<TasteReportResponse.TagCount> tags, List<TasteReportResponse.GenreRatio> genres,
		Tendency tendency) {
		StringBuilder keyword = new StringBuilder();
		if (!tags.isEmpty()) {
			keyword.append(tags.getFirst().tag().name()).append(' ');
		}
		if (!genres.isEmpty()) {
			keyword.append(genres.getFirst().genre().name()).append(' ');
		}
		keyword.append(switch (tendency) {
			case GENEROUS -> "애호가";
			case STRICT -> "깐깐한 평론가";
			case BALANCED -> "디거";
		});
		return keyword.toString();
	}

	private static double average(int[] histogram) {
		long sum = 0;
		long count = 0;
		for (int i = 0; i < histogram.length; i++) {
			sum += (long)(i + 1) * histogram[i];
			count += histogram[i];
		}
		return count == 0 ? 0 : (double)sum / count;
	}

	private static double ratio(int part, int total) {
		return total == 0 ? 0 : Math.round((double)part / total * 100) / 100.0;
	}
}
