package com.be16_2nd.SmartFridge.recipe.source;

import com.be16_2nd.SmartFridge.common.exception.BusinessException;
import com.be16_2nd.SmartFridge.common.exception.ErrorCode;

/** 레시피 공공데이터 API 호출 실패 (502) */
public class RecipeSourceException extends BusinessException {
    public RecipeSourceException(String message) {
        super(ErrorCode.RECIPE_SOURCE_FAILED, message);
    }

    public RecipeSourceException(String message, Throwable cause) {
        super(ErrorCode.RECIPE_SOURCE_FAILED, message, cause);
    }
}
