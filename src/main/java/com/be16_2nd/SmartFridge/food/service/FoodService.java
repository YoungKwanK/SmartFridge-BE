package com.be16_2nd.SmartFridge.food.service;

import com.be16_2nd.SmartFridge.common.exception.BusinessException;
import com.be16_2nd.SmartFridge.common.exception.ErrorCode;
import com.be16_2nd.SmartFridge.common.service.FridgeAccessValidator;
import com.be16_2nd.SmartFridge.fridge.domain.Type;
import com.be16_2nd.SmartFridge.food.domain.Food;
import com.be16_2nd.SmartFridge.food.domain.FoodHistory;
import com.be16_2nd.SmartFridge.food.dto.*;
import com.be16_2nd.SmartFridge.food.repository.FoodHistoryRepository;
import com.be16_2nd.SmartFridge.food.repository.FoodRepository;
import com.be16_2nd.SmartFridge.member.domain.Member;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@Transactional
@RequiredArgsConstructor
public class FoodService {

    private final FoodRepository foodRepository;
    private final FoodHistoryRepository foodHistoryRepository;
    private final FridgeAccessValidator fridgeAccessValidator;

    private static final int MAX_REGISTER_COUNT = 30;
    private static final int MAX_BULK_FINISH_COUNT = 50;

    public List<FoodResDto> registerFood(Long fridgeId, List<FoodCreateDto> foodCreateDtoList) {
        if (foodCreateDtoList == null || foodCreateDtoList.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "등록할 식품이 없습니다.");
        }
        if (foodCreateDtoList.size() > MAX_REGISTER_COUNT) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "식품은 한 번에 최대 " + MAX_REGISTER_COUNT + "개까지 등록할 수 있습니다.");
        }

        // 등록은 목록으로 받아 @Valid가 적용되지 않으므로 여기서 확인한다
        foodCreateDtoList.forEach(dto -> validateQuantity(dto.getQuantity()));

        FridgeAccessValidator.FridgeContext context = fridgeAccessValidator.validate(fridgeId);
        List<Food> foods = foodCreateDtoList.stream()
                .map(dto -> dto.toEntity(context.member(), context.fridge()))
                .toList();
        List<Food> savedFoods = foodRepository.saveAll(foods);

        return savedFoods.stream().map(FoodResDto::fromEntity).toList();
    }

    @Transactional(readOnly = true)
    // 페이징 없이 조건에 맞는 식품을 유통기한이 가까운 순서로 전부 돌려준다 (카테고리, 보관방식 등은 화면에서 거름)
    public List<FoodResDto> getFoodsByRole(Long fridgeId, FoodSearchDto foodSearchDto, Boolean isShared) {
        FridgeAccessValidator.FridgeContext context = fridgeAccessValidator.validate(fridgeId);

        Specification<Food> specification = createFoodSpecification(fridgeId, context.type(), context.member(), isShared, foodSearchDto);

        return foodRepository.findAll(specification, Sort.by(Sort.Direction.ASC, "expirationDateTime"))
                .stream()
                .map(FoodResDto::fromEntity)
                .toList();
    }


    /**
     * 식품 정보를 고친다. 수량을 줄이면서 줄어든 만큼을 먹었는지 버렸는지(reducedResult) 알려 주면
     * 그 수량만큼 기록을 남긴다. reducedResult를 비우면 잘못 입력한 수량을 고치는 것으로 보고 기록하지 않는다.
     */
    public FoodResDto updateFood(Long fridgeId, Long foodId, FoodUpdateDto foodUpdateDto) {
        validateQuantity(foodUpdateDto.getQuantity());
        FridgeAccessValidator.FridgeContext context = fridgeAccessValidator.validate(fridgeId);
        Food food = findHandleableFood(context, fridgeId, foodId);

        int reducedQuantity = food.getQuantity() - foodUpdateDto.getQuantity();
        Food updatedFood = food.updateFood(foodUpdateDto);

        if (reducedQuantity > 0 && foodUpdateDto.getReducedResult() != null) {
            foodHistoryRepository.save(
                    FoodHistory.of(updatedFood, foodUpdateDto.getReducedResult(), reducedQuantity, LocalDateTime.now()));
        }
        return FoodResDto.fromEntity(updatedFood);
    }

    // 수량이 0개 이하인 식품은 두지 않는다. 다 먹었거나 버렸다면 정리하기(finish)로 뺀다.
    private void validateQuantity(Integer quantity) {
        if (quantity == null || quantity < 1) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "수량은 1개 이상이어야 해요. 다 먹었거나 버렸다면 정리하기를 이용해 주세요.");
        }
    }

    // 잘못 등록한 식품을 지울 때 사용. 기록을 남기지 않는다.
    public void deleteFood(Long fridgeId, Long foodId) {
        FridgeAccessValidator.FridgeContext context = fridgeAccessValidator.validate(fridgeId);
        Food food = findHandleableFood(context, fridgeId, foodId);
        foodRepository.delete(food);
    }

    // 다 먹었거나 버린 식품을 기록으로 남기고 냉장고에서 뺀다.
    public void finishFood(Long fridgeId, Long foodId, FoodFinishDto foodFinishDto) {
        if (foodFinishDto == null || foodFinishDto.getResult() == null) {
            throw new BusinessException(ErrorCode.FOOD_FINISH_RESULT_REQUIRED);
        }
        FridgeAccessValidator.FridgeContext context = fridgeAccessValidator.validate(fridgeId);
        Food food = findHandleableFood(context, fridgeId, foodId);

        foodHistoryRepository.save(FoodHistory.of(food, foodFinishDto.getResult(), LocalDateTime.now()));
        foodRepository.delete(food);
    }

    /**
     * 여러 식품을 한 번에 소비·폐기로 처리한다. 하나라도 처리할 수 없으면 아무것도 처리하지 않는다.
     * 기록은 식품마다 하나씩, 단건 처리와 같은 값으로 남긴다.
     */
    public FoodBulkResDto finishFoods(Long fridgeId, FoodBulkFinishDto dto) {
        if (dto == null || dto.getResult() == null) {
            throw new BusinessException(ErrorCode.FOOD_FINISH_RESULT_REQUIRED);
        }
        List<Long> foodIds = validateBulkIds(dto.getFoodIds());
        FridgeAccessValidator.FridgeContext context = fridgeAccessValidator.validate(fridgeId);
        List<Food> foods = findHandleableFoods(context, fridgeId, foodIds);

        LocalDateTime now = LocalDateTime.now();
        foodHistoryRepository.saveAll(foods.stream()
                .map(food -> FoodHistory.of(food, dto.getResult(), now))
                .toList());
        foodRepository.deleteAll(foods);
        return toBulkRes(foods);
    }

    /**
     * 처리하지 않고 확인만 한다: 모두 이 냉장고에 있고 요청한 회원이 다룰 수 있는 식품인지.
     * AI 에이전트가 제안을 만들 때 쓴다 (실행 전에 확인 카드에 보여 줄 식품 정보도 함께 돌려준다).
     */
    @Transactional(readOnly = true)
    public List<FoodResDto> getHandleableFoods(Long fridgeId, List<Long> foodIds) {
        List<Long> ids = validateBulkIds(foodIds);
        FridgeAccessValidator.FridgeContext context = fridgeAccessValidator.validate(fridgeId);
        return findHandleableFoods(context, fridgeId, ids).stream()
                .map(FoodResDto::fromEntity)
                .toList();
    }

    // 비어 있거나 너무 많은 요청을 막고, 같은 식품이 두 번 들어오면 한 번만 남긴다 (요청 순서 유지)
    private List<Long> validateBulkIds(List<Long> foodIds) {
        if (foodIds == null || foodIds.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "처리할 식품을 선택해 주세요.");
        }
        if (foodIds.stream().anyMatch(Objects::isNull)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "식품 ID가 비어 있어요.");
        }
        List<Long> distinctIds = foodIds.stream().distinct().toList();
        if (distinctIds.size() > MAX_BULK_FINISH_COUNT) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "식품은 한 번에 최대 " + MAX_BULK_FINISH_COUNT + "개까지 처리할 수 있어요.");
        }
        return distinctIds;
    }

    /**
     * 여러 식품을 한 번에 찾고, 모두 이 냉장고에 있고 요청한 회원이 다룰 수 있는지 확인한다.
     * 확인을 전부 마친 뒤에만 쓰기를 하도록 모든 식품에 단건과 같은 검사(checkHandleable)를 먼저 적용한다.
     */
    private List<Food> findHandleableFoods(FridgeAccessValidator.FridgeContext context, Long fridgeId, List<Long> foodIds) {
        Map<Long, Food> foundById = foodRepository.findAllById(foodIds).stream()
                .collect(Collectors.toMap(Food::getId, food -> food));

        List<Long> missingIds = foodIds.stream().filter(id -> !foundById.containsKey(id)).toList();
        if (!missingIds.isEmpty()) {
            throw new BusinessException(ErrorCode.FOOD_NOT_FOUND, "식품을 찾을 수 없어요. ID: " + missingIds);
        }

        List<Food> foods = foodIds.stream().map(foundById::get).toList();
        foods.forEach(food -> checkHandleable(context, fridgeId, food));
        return foods;
    }

    private FoodBulkResDto toBulkRes(List<Food> foods) {
        return FoodBulkResDto.builder()
                .count(foods.size())
                .names(foods.stream().map(Food::getName).toList())
                .build();
    }

    /**
     * 식품을 찾고, 요청한 회원이 이 식품을 수정·삭제·처리할 수 있는지 확인한다.
     * 식품 목록에 보이는 범위와 같다: 관리자는 전부, 일반 멤버는 공유식품과 자기 식품만.
     */
    private Food findHandleableFood(FridgeAccessValidator.FridgeContext context, Long fridgeId, Long foodId) {
        Food food = foodRepository.findById(foodId)
                .orElseThrow(() -> new BusinessException(ErrorCode.FOOD_NOT_FOUND, "식품을 찾을 수 없어요. ID: " + foodId));
        checkHandleable(context, fridgeId, food);
        return food;
    }

    // 단건·일괄 처리가 함께 쓰는 검사: 이 냉장고의 식품인지, 요청한 회원이 다룰 수 있는지
    private void checkHandleable(FridgeAccessValidator.FridgeContext context, Long fridgeId, Food food) {
        if (!food.getFridge().getId().equals(fridgeId)) {
            throw new BusinessException(ErrorCode.FOOD_NOT_IN_FRIDGE, "이 냉장고에 없는 식품이에요. ID: " + food.getId());
        }
        if (!canHandle(context, food)) {
            throw new BusinessException(ErrorCode.FOOD_NOT_EDITABLE, "다른 멤버의 비공유 식품은 수정하거나 삭제할 수 없어요: " + food.getName());
        }
    }

    private boolean canHandle(FridgeAccessValidator.FridgeContext context, Food food) {
        if (context.type() == Type.MANAGER) {
            return true;
        }
        if (Boolean.TRUE.equals(food.getIsShared())) {
            return true;
        }
        Member owner = food.getMember();
        return owner != null && owner.getId().equals(context.member().getId());
    }

    @Transactional(readOnly = true)
    public FoodStatResDto foodStats(Long fridgeId) {

        FridgeAccessValidator.FridgeContext context = fridgeAccessValidator.validate(fridgeId);
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime threeDaysLater = now.plusDays(3);

        long totalCount;
        long expiredCount;
        long expiringSoonCount;

        // 사용자의 역할을 확인합니다.
        if (context.type() == Type.MANAGER) {
            // MANAGER는 냉장고의 모든 음식 통계를 조회합니다.
            totalCount = foodRepository.countByFridgeId(fridgeId);
            expiredCount = foodRepository.countByFridgeIdAndExpirationDateTimeBefore(fridgeId, now);
            expiringSoonCount = foodRepository.countByFridgeIdAndExpirationDateTimeBetween(fridgeId, now, threeDaysLater);
        } else {
            // COMMON 사용자는 자신이 등록한 음식 통계만 조회합니다.
            UUID memberId = context.member().getId();
            totalCount = foodRepository.countByFridgeIdAndMemberId(fridgeId, memberId);
            expiredCount = foodRepository.countByFridgeIdAndMemberIdAndExpirationDateTimeBefore(fridgeId, memberId, now);
            expiringSoonCount = foodRepository.countByFridgeIdAndMemberIdAndExpirationDateTimeBetween(fridgeId, memberId, now, threeDaysLater);
        }

    long freshCount = totalCount - expiredCount - expiringSoonCount;

    return FoodStatResDto.builder()
            .totalCount(totalCount)
            .freshCount(freshCount)
            .expiringSoonCount(expiringSoonCount)
            .expiredCount(expiredCount)
            .build();
}

    private Specification<Food> createFoodSpecification(Long fridgeId, Type userType, Member member, Boolean isShared, FoodSearchDto searchDto) {
        return (root, query, cb) -> {
            List<Predicate> predicateList = new ArrayList<>();
            predicateList.add(cb.equal(root.get("fridge").get("id"), fridgeId));

            if (userType == Type.MANAGER && searchDto.getViewAll()) {

            } else {
                Predicate isSharedPredicate = cb.equal(root.get("isShared"), true);
                Predicate isMyFoodPredicate = cb.equal(root.get("member"), member);
                predicateList.add(cb.or(isSharedPredicate, isMyFoodPredicate));
            }

            if (isShared != null) {
                predicateList.add(cb.equal(root.get("isShared"), isShared));
            }
            if (searchDto.getCategory() != null) {
                predicateList.add(cb.equal(root.get("category"), searchDto.getCategory()));
            }
            if (StringUtils.hasText(searchDto.getFoodName())) {
                predicateList.add(cb.like(root.get("name"), "%" + searchDto.getFoodName() + "%"));
            }
            // 유통기한 필터
            addFilterPredicate(predicateList, searchDto.getFilterType(), cb, root);

            return cb.and(predicateList.toArray(new Predicate[0]));
        };
    }

    private void addFilterPredicate(List<Predicate> predicates, FoodFilterType filterType, CriteriaBuilder cb, Root<Food> root) {
        if (filterType == null || filterType == FoodFilterType.ALL) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        LocalDate today = LocalDate.now();
        switch (filterType) {
            case EXPIRED:
                predicates.add(cb.lessThan(root.get("expirationDateTime"), now));
                break;
            case EXPIRES_TODAY:
                LocalDateTime startOfToday = today.atStartOfDay();
                LocalDateTime endOfToday = today.plusDays(1).atStartOfDay();
                predicates.add(cb.between(root.get("expirationDateTime"), startOfToday, endOfToday));
                break;
            case EXPIRES_IN_THREE_DAYS:
                LocalDateTime threeDaysLater = today.plusDays(3).atStartOfDay();
                predicates.add(cb.between(root.get("expirationDateTime"), now, threeDaysLater));
                break;
        }
    }
}