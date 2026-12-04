package com.be16_2nd.SmartFridge.recipe.ingredient;

import com.be16_2nd.SmartFridge.recipe.ingredient.IngredientParser.ParsedIngredient;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 재료 문자열 파서 단위 테스트. 입력은 식품안전나라 COOKRCP01 실제 응답에서 가져왔다.
 */
class IngredientParserTest {

    @Test
    void 요리이름_줄과_고명_제목은_건너뛰고_재료와_분량을_나눈다() {
        String text = """
                새우두부계란찜
                연두부 75g(3/4모), 칵테일새우 20g(5마리), 달걀 30g(1/2개), 생크림 13g(1큰술), 설탕 5g(1작은술), 무염버터 5g(1작은술)
                고명
                시금치 10g(3줄기)""";

        List<ParsedIngredient> result = IngredientParser.parse(text);

        assertThat(result).extracting(ParsedIngredient::name)
                .containsExactly("연두부", "칵테일새우", "달걀", "생크림", "설탕", "무염버터", "시금치");
        assertThat(result.get(0).amount()).isEqualTo("75g(3/4모)");
        assertThat(result.get(6).amount()).isEqualTo("10g(3줄기)");
    }

    @Test
    void 인분_표시와_양념장_제목을_떼고_손질_방법을_뺀다() {
        String text = """
                [1인분]조선부추 50g, 날콩가루 7g(1⅓작은술)
                ·양념장 : 저염간장 3g(2/3작은술), 다진 대파 5g(1작은술), 다진 마늘 2g(1/2쪽), 참깨 약간""";

        List<ParsedIngredient> result = IngredientParser.parse(text);

        assertThat(result).extracting(ParsedIngredient::name)
                .containsExactly("조선부추", "날콩가루", "저염간장", "대파", "마늘", "참깨");
        assertThat(result).extracting(ParsedIngredient::amount)
                .containsExactly("50g", "7g(1⅓작은술)", "3g(2/3작은술)", "5g(1작은술)", "2g(1/2쪽)", "약간");
    }

    @Test
    void 콜론만_있는_제목_줄과_줄_끝_쉼표를_처리한다() {
        String text = """
                ●방울토마토 소박이 :\s
                방울토마토 150g(5개), 양파 10g(3×1cm), 부추 10g(5줄기)
                ●양념장 :\s
                고춧가루 4g(1작은술), 물 2ml(1/3작은술), 통깨 약간
                북엇국
                북어채 25g(15개), 양파 40g(1/4개),
                표고버섯 20g(2장), 물 300ml(1½컵)""";

        List<ParsedIngredient> result = IngredientParser.parse(text);

        assertThat(result).extracting(ParsedIngredient::name)
                .containsExactly("방울토마토", "양파", "부추", "고춧가루", "물", "통깨",
                        "북어채", "양파", "표고버섯", "물");
    }

    @Test
    void 이름의_괄호_설명은_빼고_괄호_안_쉼표로_나누지_않는다() {
        List<ParsedIngredient> result = IngredientParser.parse("두부(부침용, 단단한 것) 100g, 돼지고기(앞다리살 100g)");

        assertThat(result).extracting(ParsedIngredient::name).containsExactly("두부", "돼지고기");
        assertThat(result.get(0).amount()).isEqualTo("100g");
    }

    @Test
    void 괄호_짝이_안_맞는_원본은_쉼표로만_나눈다() {
        // 실제 데이터 781번 "갯벌의 여왕 모시조개의 달콤한 유혹"
        List<ParsedIngredient> result = IngredientParser.parse(
                "바지락(모시조개( 200g(30개), 양파 15g(2*4cm), 마늘 10g(2쪽), 후추 약간");

        assertThat(result).extracting(ParsedIngredient::name).containsExactly("바지락", "양파", "마늘", "후추");
        assertThat(result.get(0).amount()).isEqualTo("200g(30개)");
    }

    @Test
    void 분량이_괄호_안에만_있으면_괄호를_벗긴다() {
        // 실제 데이터 1121번 "감자주스"
        List<ParsedIngredient> result = IngredientParser.parse("감자(400g), 우유(200g), 설탕(10g), 다진 마늘(10g), 삼색분말(각 10g)");

        assertThat(result).containsExactly(
                new ParsedIngredient("감자", "400g"),
                new ParsedIngredient("우유", "200g"),
                new ParsedIngredient("설탕", "10g"),
                new ParsedIngredient("마늘", "10g"),
                new ParsedIngredient("삼색분말", "각 10g"));
    }

    @Test
    void 분량_뒤에_붙은_괄호와_이름의_괄호_설명은_그대로_다룬다() {
        List<ParsedIngredient> result = IngredientParser.parse("연두부 75g(3/4모), 두부(부침용) 100g, 돼지고기(앞다리살 100g)");

        assertThat(result).containsExactly(
                new ParsedIngredient("연두부", "75g(3/4모)"),
                new ParsedIngredient("두부", "100g"),
                new ParsedIngredient("돼지고기", "앞다리살 100g"));
    }

    @Test
    void 줄_중간의_소스소개_라벨은_앞_재료를_버리지_않는다() {
        // 실제 데이터 724번 "쇠고기 채소볶음" (원본은 한 줄)
        List<ParsedIngredient> result = IngredientParser.parse(
                "쇠고기 40g, 생표고버섯 16g, 정종 2g, 식용유 9g [소스소개]쇠고기밑간양념:전분 2g, 달걀 2g");

        assertThat(result).extracting(ParsedIngredient::name)
                .containsExactly("쇠고기", "생표고버섯", "정종", "식용유", "전분", "달걀");
        assertThat(result).extracting(ParsedIngredient::amount)
                .containsExactly("40g", "16g", "2g", "9g", "2g", "2g");
    }

    @Test
    void 닫히지_않은_태그와_분량_뒤_라벨과_br_줄바꿈을_처리한다() {
        // 실제 데이터 1022번, 986번, 706번
        List<ParsedIngredient> result = IngredientParser.parse(
                "감자 40g, 오이 10g [소스소개 단촛물 : 물60g, 식초 1.5g\n"
                        + "달걀 12g, 토마토 120g  토마토소스 : 셀러리 8g\n"
                        + "배 12g [소스소개] 고기재움장 : 포도주 2.5g<br />후춧가루 0.1g");

        assertThat(result).extracting(ParsedIngredient::name)
                .containsExactly("감자", "오이", "물", "식초", "달걀", "토마토", "셀러리", "배", "포도주", "후춧가루");
    }

    @Test
    void 괄호_안의_콜론은_라벨로_보지_않는다() {
        List<ParsedIngredient> result = IngredientParser.parse("소스 : 간장(1:2 희석) 10g, 식초 5g");

        assertThat(result).containsExactly(
                new ParsedIngredient("간장", "10g"),
                new ParsedIngredient("식초", "5g"));
    }

    @Test
    void 분량이_너무_길면_자르고_이름이_너무_길면_버린다() {
        ParsedIngredient longAmount = IngredientParser.parseItem("소금 1" + "가".repeat(200));
        ParsedIngredient longName = IngredientParser.parseItem("가".repeat(40) + " 10g");

        assertThat(longAmount.amount()).hasSize(IngredientParser.MAX_AMOUNT_LENGTH);
        assertThat(longName).isNull();
    }

    @Test
    void 콜론_없이_붙은_구역_이름을_뗀다() {
        // 실제 데이터 "해산물두부샌드", "묵은지가지말이", "고구마두부스테이크", "봄주먹밥", "현미톳주먹밥"
        List<ParsedIngredient> result = IngredientParser.parse("""
                재료 두부(80g), 새우(20g)
                고기 삶는 재료 양파(15g), 월계수잎(2g)
                스테이크재료 두부(200g), 고구마(130g)
                두부강된장 참기름(10g), 다진 양파(14g)
                주먹밥 데친 꼬막살(14g), 밥(100g)
                콩나물무침 콩나물(50g)
                단촛물 설탕(5g)
                현미(100g), 밥 밑간 참기름(4g), 톳 무침양념 설탕(2g)""");

        assertThat(result).extracting(ParsedIngredient::name).containsExactly(
                "두부", "새우", "양파", "월계수잎", "두부", "고구마", "참기름", "양파", "꼬막살", "밥",
                "콩나물", "설탕", "현미", "참기름", "설탕");
        assertThat(result.get(0).amount()).isEqualTo("80g");
    }

    @Test
    void 두_낱말_재료_이름은_구역_이름으로_보지_않는다() {
        List<ParsedIngredient> result = IngredientParser.parse("에멘탈 치즈(20g), 토마토 소스(50g), 노란 파프리카(10g)");

        assertThat(result).extracting(ParsedIngredient::name).containsExactly("에멘탈 치즈", "토마토 소스", "노란 파프리카");
    }

    @Test
    void 꺾쇠_라벨과_HTML_태그를_처리한다() {
        // 실제 데이터 "살레마이슈", "나스와 샐러드"
        List<ParsedIngredient> result = IngredientParser.parse("""
                주재료 > 바나나 60g, 양파 24g
                토 핑 > 방울토마토 36g
                크림치즈 > 우유 875ml, 소금 1g, 초코크림 > 아몬드가루 85g
                캔참치 20g<strong>[드래싱]</strong> 올리브오일 2g""");

        assertThat(result).extracting(ParsedIngredient::name).containsExactly(
                "바나나", "양파", "방울토마토", "우유", "소금", "아몬드가루", "캔참치", "올리브오일");
    }

    @Test
    void 붙여_쓴_손질_크기_표현과_번호를_뗀다() {
        List<ParsedIngredient> result = IngredientParser.parse(
                "두부작은것 40g, 당근다진것 10g, 돼지고기갈은것 10g, 무청시래기 불린 것 50g, "
                        + "다진당근 14g, 소금① 3g, 두유② 25ml, 깐밤 2개");

        assertThat(result).extracting(ParsedIngredient::name).containsExactly(
                "두부", "당근", "돼지고기", "무청시래기", "당근", "소금", "두유", "깐밤");
    }

    @Test
    void 분량_괄호_뒤에_쉼표가_빠지면_나눈다() {
        // 실제 데이터 "소불고기" (원본에 쉼표가 빠져 있다)
        List<ParsedIngredient> result = IngredientParser.parse(
                "•필수 재료 : 소불고기(120g), 배(20g), 정종(5g) 양배추(10g), 두부(부침용) 100g");

        assertThat(result).containsExactly(
                new ParsedIngredient("소불고기", "120g"),
                new ParsedIngredient("배", "20g"),
                new ParsedIngredient("정종", "5g"),
                new ParsedIngredient("양배추", "10g"),
                new ParsedIngredient("두부", "100g"));
    }

    @Test
    void 대안_표기와_덧붙인_말을_정리한다() {
        List<ParsedIngredient> result = IngredientParser.parse(
                "부추또는실파 10g, 상추/로메인 20g, 설탕 기호에 따라, 물 필요량, 민트 장식용 1g, 검정깨묵 각 50g, \"배추 100g");

        assertThat(result).extracting(ParsedIngredient::name)
                .containsExactly("부추", "상추", "설탕", "물", "민트", "검정깨묵", "배추");
        assertThat(result.get(2).amount()).isEqualTo("기호에 따라");
    }

    @Test
    void 분량이_없으면_분량은_null() {
        List<ParsedIngredient> result = IngredientParser.parse("소금, 후추");

        assertThat(result).containsExactly(new ParsedIngredient("소금", null), new ParsedIngredient("후추", null));
    }

    @Test
    void 비어있으면_빈_목록() {
        assertThat(IngredientParser.parse(null)).isEmpty();
        assertThat(IngredientParser.parse("  \n ")).isEmpty();
    }
}
