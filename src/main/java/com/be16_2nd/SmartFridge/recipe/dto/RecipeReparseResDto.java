package com.be16_2nd.SmartFridge.recipe.dto;

import java.util.List;

/**
 * 저장된 재료 문자열로 레시피 재료를 다시 나눈 결과
 *
 * @param recipeCount        다시 나눈 레시피 수
 * @param deletedIngredients 어느 레시피도 쓰지 않게 되어 지운 재료 수
 * @param unknownIngredients 재료 사전에 없는 이름과 등장한 레시피 수 (많은 순, 사전 보강용)
 */
public record RecipeReparseResDto(
        int recipeCount,
        int deletedIngredients,
        List<RecipeImportResDto.UnknownIngredient> unknownIngredients
) {
}
