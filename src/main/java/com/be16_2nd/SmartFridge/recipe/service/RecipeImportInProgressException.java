package com.be16_2nd.SmartFridge.recipe.service;

import com.be16_2nd.SmartFridge.common.exception.BusinessException;
import com.be16_2nd.SmartFridge.common.exception.ErrorCode;

/** 레시피 적재가 이미 돌고 있을 때 (409) */
public class RecipeImportInProgressException extends BusinessException {
    public RecipeImportInProgressException() {
        super(ErrorCode.RECIPE_IMPORT_IN_PROGRESS);
    }
}
