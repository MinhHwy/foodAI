package com.foodai.backend.service;

import com.foodai.backend.dto.request.CreateDiaryMealRequest;
import com.foodai.backend.dto.request.UpdateDiaryItemRequest;
import com.foodai.backend.dto.request.UpdateDiaryMealRequest;
import com.foodai.backend.dto.response.DiaryResponse;
import com.foodai.backend.entity.DiaryItem;
import com.foodai.backend.entity.DiaryMeal;
import com.foodai.backend.entity.Food;
import com.foodai.backend.entity.RecognitionItem;
import com.foodai.backend.entity.RecognitionSession;
import com.foodai.backend.entity.User;
import com.foodai.backend.exception.FoodApiException;
import com.foodai.backend.nutrition.dto.DailyNutritionDto;
import com.foodai.backend.nutrition.service.DailyNutritionService;
import com.foodai.backend.repository.DiaryItemRepository;
import com.foodai.backend.repository.DiaryMealRepository;
import com.foodai.backend.repository.FoodRepository;
import com.foodai.backend.repository.RecognitionItemRepository;
import com.foodai.backend.repository.UserSettingsRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** [BE-09] Diary persistence, user ownership and immutable nutrition snapshots. */
@Service
public class FoodDiaryService {
    private final DiaryMealRepository meals;
    private final DiaryItemRepository diaryItems;
    private final FoodRepository foods;
    private final RecognitionItemRepository recognitionItems;
    private final UserSettingsRepository settings;
    private final NutritionCalculator calculator;
    /** HITL variant/portion resolver; null only in legacy unit tests that predate variants. */
    private final CatalogSelectionResolver resolver;
    private final DailyNutritionService dailyNutrition;

    public FoodDiaryService(DiaryMealRepository meals, DiaryItemRepository diaryItems,
                            FoodRepository foods, RecognitionItemRepository recognitionItems,
                            UserSettingsRepository settings, NutritionCalculator calculator) {
        this(meals, diaryItems, foods, recognitionItems, settings, calculator, null, null);
    }

    public FoodDiaryService(DiaryMealRepository meals, DiaryItemRepository diaryItems,
                            FoodRepository foods, RecognitionItemRepository recognitionItems,
                            UserSettingsRepository settings, NutritionCalculator calculator,
                            CatalogSelectionResolver resolver) {
        this(meals, diaryItems, foods, recognitionItems, settings, calculator, resolver, null);
    }

    @Autowired
    public FoodDiaryService(DiaryMealRepository meals, DiaryItemRepository diaryItems,
                            FoodRepository foods, RecognitionItemRepository recognitionItems,
                            UserSettingsRepository settings, NutritionCalculator calculator,
                            CatalogSelectionResolver resolver,
                            DailyNutritionService dailyNutrition) {
        this.meals = meals;
        this.diaryItems = diaryItems;
        this.foods = foods;
        this.recognitionItems = recognitionItems;
        this.settings = settings;
        this.calculator = calculator;
        this.resolver = resolver;
        this.dailyNutrition = dailyNutrition;
    }

    @Transactional
    public DiaryResponse.Meal create(User user, CreateDiaryMealRequest request) {
        ZoneId zone = zone(user);
        DiaryMeal meal = new DiaryMeal();
        meal.setUser(user);
        meal.setMealType(request.mealType());
        meal.setEatenAtUtc(utc(request.eatenAt()));
        meal.setLocalMealDate(request.eatenAt().atZoneSameInstant(zone).toLocalDate());
        meal.setNotes(request.notes());
        boolean recognized = request.items().stream().anyMatch(i -> i.recognitionItemId() != null);
        meal.setSourceType(recognized ? DiaryMeal.SourceType.RECOGNITION : DiaryMeal.SourceType.MANUAL);
        meal = meals.save(meal);

        Set<Long> usedRecognitionItems = new HashSet<>();
        for (CreateDiaryMealRequest.Item requestItem : request.items()) {
            if ((requestItem.foodId() == null) == (requestItem.recognitionItemId() == null)) {
                throw bad("Exactly one of foodId or recognitionItemId must be provided per item.");
            }
            RecognitionItem recognition = null;
            Food food;
            BigDecimal grams = requestItem.consumedGrams();
            BigDecimal multiplier = requestItem.portionMultiplier();
            if (requestItem.recognitionItemId() != null) {
                Long id = requestItem.recognitionItemId();
                if (!usedRecognitionItems.add(id)) {
                    throw bad("Duplicate recognitionItemId in one meal.");
                }
                // Lock the recognition row to serialize two requests attempting to log the same item.
                recognition = recognitionItems.findLockedById(id)
                        .orElseThrow(() -> notFound("Recognition item not found."));
                if (!user.getId().equals(recognition.getSession().getUser().getId())) {
                    throw notFound("Recognition item not found.");
                }
                if (recognition.getSession().getStatus() != RecognitionSession.Status.COMPLETED ||
                        recognition.getItemStatus() != RecognitionItem.ItemStatus.CONFIRMED ||
                        recognition.getSelectedFood() == null) {
                    throw new FoodApiException(HttpStatus.CONFLICT, "Recognition item must be confirmed first.");
                }
                if (diaryItems.existsByRecognitionItemId(id)) {
                    throw new FoodApiException(HttpStatus.CONFLICT, "Recognition item is already in the diary.");
                }
                food = recognition.getSelectedFood();
                if (grams == null && multiplier == null && !requestItem.hasHitlSelection()
                        && reviewedSelection(recognition) == null) {
                    grams = recognition.getEstimatedGrams();
                    multiplier = recognition.getPortionMultiplier();
                }
            } else {
                food = foods.findById(requestItem.foodId())
                        .orElseThrow(() -> notFound("Food not found."));
            }
            requirePublished(food);
            CatalogSelectionResolver.Selection hitl = hitlSelection(food, recognition, requestItem);
            if (hitl != null) {
                if (hitl.grams() == null) {
                    throw bad("Vui lòng nhập khối lượng hoặc chọn khẩu phần.");
                }
                DiaryItem entry = new DiaryItem();
                entry.setMeal(meal);
                entry.setFood(food);
                entry.setRecognitionItem(recognition);
                writeHitlSnapshot(entry, hitl);
                diaryItems.save(entry);
                continue;
            }
            grams = calculateGrams(food, grams, multiplier);
            multiplier = calculator.multiplier(grams, food, multiplier);
            validateStorageAmounts(grams, multiplier);
            DiaryItem entry = new DiaryItem();
            entry.setMeal(meal);
            entry.setFood(food);
            entry.setRecognitionItem(recognition);
            writeNutritionSnapshot(entry, food, grams, multiplier);
            diaryItems.save(entry);
        }
        return detail(meal);
    }

    @Transactional(readOnly = true)
    public DiaryResponse.Meal get(User user, Long mealId) {
        return detail(ownedMeal(user, mealId));
    }

    @Transactional(readOnly = true)
    public DiaryResponse.History history(User user, LocalDate from, LocalDate to) {
        if (from == null || to == null || from.isAfter(to) || ChronoUnit.DAYS.between(from, to) > 366) {
            throw bad("Date range must be valid and at most 366 days.");
        }
        List<DiaryMeal> result = meals.findByUserIdAndLocalMealDateBetweenOrderByEatenAtUtcDesc(
                user.getId(), from, to);
        List<Long> ids = result.stream().map(DiaryMeal::getId).toList();
        Map<Long, List<DiaryItem>> itemIndex = new HashMap<>();
        if (!ids.isEmpty()) {
            for (DiaryItem item : diaryItems.findByMealIdInOrderByIdAsc(ids)) {
                itemIndex.computeIfAbsent(item.getMeal().getId(), key -> new ArrayList<>()).add(item);
            }
        }
        List<DiaryResponse.Meal> details = result.stream()
                .map(meal -> toResponse(meal, itemIndex.getOrDefault(meal.getId(), List.of())))
                .toList();
        List<DiaryResponse.Item> all = details.stream().flatMap(m -> m.items().stream()).toList();
        DiaryResponse.Summary summary = NutritionSummary.of(all.stream().map(DiaryResponse.Item::nutrition).toList(),
                all.stream().anyMatch(DiaryResponse.Item::unverified));
        DailyNutritionDto daily = (from.equals(to) && dailyNutrition != null && user != null && user.getId() != null)
                ? dailyNutrition.summarize(user.getId(), from)
                : null;
        return new DiaryResponse.History(from, to, summary.total(), details, summary, daily);
    }

    @Transactional(readOnly = true)
    public DailyNutritionDto dailyNutrition(User user, LocalDate date) {
        zone(user); // Validate user timezone setting consistently (409 on invalid zone).
        if (dailyNutrition == null) {
            throw new FoodApiException(HttpStatus.SERVICE_UNAVAILABLE, "Daily nutrition service is unavailable.");
        }
        return dailyNutrition.summarize(user.getId(), date);
    }

    @Transactional
    public DiaryResponse.Meal updateMeal(User user, Long mealId, UpdateDiaryMealRequest request) {
        if (request.mealType() == null && request.eatenAt() == null && request.notes() == null) {
            throw bad("Provide mealType, eatenAt or notes to update a meal.");
        }
        DiaryMeal meal = ownedMealForUpdate(user, mealId);
        if (request.mealType() != null) meal.setMealType(request.mealType());
        if (request.eatenAt() != null) {
            meal.setEatenAtUtc(utc(request.eatenAt()));
            meal.setLocalMealDate(request.eatenAt().atZoneSameInstant(zone(user)).toLocalDate());
        }
        if (request.notes() != null) meal.setNotes(request.notes());
        return detail(meals.save(meal));
    }

    @Transactional
    public DiaryResponse.Meal updateItem(User user, Long mealId, Long itemId,
                                         UpdateDiaryItemRequest request) {
        DiaryMeal meal = ownedMealForUpdate(user, mealId);
        if (request.empty()) {
            throw bad("Provide foodId, consumedGrams or portionMultiplier to update an item.");
        }
        DiaryItem item = diaryItems.findByIdAndMealId(itemId, mealId)
                .orElseThrow(() -> notFound("Diary item not found."));
        if (updateHitlItem(item, request)) {
            diaryItems.save(item);
            return detail(meal);
        }
        boolean replacement = request.foodId() != null &&
                !Objects.equals(request.foodId(), item.getFood() == null ? null : item.getFood().getId());
        if (replacement) {
            Food food = foods.findById(request.foodId()).orElseThrow(() -> notFound("Food not found."));
            requirePublished(food);
            BigDecimal grams = calculateGrams(food, request.consumedGrams(), request.portionMultiplier());
            BigDecimal portion = calculator.multiplier(grams, food, request.portionMultiplier());
            validateStorageAmounts(grams, portion);
            item.setVariant(null); // the old variant belongs to the old food (FK variant_id, food_id)
            item.setFood(food);
            writeNutritionSnapshot(item, food, grams, portion);
        } else {
            Map<String, Object> basis = DiaryNutritionSnapshot.basis(item);
            BigDecimal grams = request.consumedGrams();
            BigDecimal portion = request.portionMultiplier();
            BigDecimal reference = DiaryNutritionSnapshot.decimal(basis, "standardServingGrams");
            if (reference == null) {
                BigDecimal base = DiaryNutritionSnapshot.decimal(basis, "baseGrams");
                BigDecimal basePortion = DiaryNutritionSnapshot.decimal(basis, "basePortion");
                if (base != null && basePortion != null && basePortion.signum() > 0)
                    reference = base.divide(basePortion, 12, RoundingMode.HALF_UP);
            }
            if (grams == null && portion != null) {
                if (reference == null) throw bad("Historical serving weight is unknown; provide consumedGrams.");
                grams = reference.multiply(portion).setScale(2, RoundingMode.HALF_UP);
            }
            if (grams == null) grams = item.getConsumedGrams();
            if (grams != null) grams = grams.setScale(2, RoundingMode.HALF_UP);
            if (reference != null && grams != null) {
                BigDecimal ratio = grams.divide(reference, 3, RoundingMode.HALF_UP);
                portion = ratio.signum() > 0 ? ratio : null;
            }
            validateStorageAmounts(grams, portion);
            DiaryResponse.Nutrition nutrition = DiaryNutritionSnapshot.calculate(basis, grams);
            if (Integer.valueOf(2).equals(basis.get("version")) && (request.consumedGrams() != null || request.portionMultiplier() != null)) {
                // v2 (HITL) snapshot: keep provenance of the quantity honest after a legacy-style edit.
                basis = new java.util.LinkedHashMap<>(basis);
                basis.put("weightSource", request.consumedGrams() != null
                        ? CatalogSelectionResolver.WeightSource.USER_ENTERED.name()
                        : CatalogSelectionResolver.WeightSource.LEGACY_MULTIPLIER.name());
                basis.put("portionKey", null);
                basis.put("portionLabel", null);
                basis.put("portionGrams", null);
                basis.put("quantity", null);
            }
            item.setNutritionSnapshot(basis);
            item.setConsumedGrams(grams);
            item.setPortionMultiplier(portion);
            setNutrition(item, nutrition);
        }
        diaryItems.save(item);
        return detail(meal);
    }

    @Transactional
    public void delete(User user, Long mealId) {
        DiaryMeal meal = ownedMealForUpdate(user, mealId);
        // Database FK: diary_items.meal_id ON DELETE CASCADE.
        meals.delete(meal);
    }

    @Transactional
    public DiaryResponse.DeleteDiaryItemResult deleteItem(User user,Long mealId,Long itemId) {
        if(mealId==null||mealId<=0||itemId==null||itemId<=0)throw bad("Invalid diary identifier.");
        DiaryMeal meal=ownedMealForUpdate(user,mealId);
        DiaryItem item=diaryItems.findByIdAndMealId(itemId,mealId).orElseThrow(()->notFound("Diary item not found."));
        diaryItems.delete(item);
        diaryItems.flush();
        List<DiaryItem> remaining=diaryItems.findByMealIdOrderByIdAsc(mealId);
        if(remaining.isEmpty()) {
            meals.delete(meal);meals.flush();
            return new DiaryResponse.DeleteDiaryItemResult(mealId,itemId,true,null);
        }
        return new DiaryResponse.DeleteDiaryItemResult(mealId,itemId,false,toResponse(meal,remaining));
    }

    private DiaryMeal ownedMealForUpdate(User user,Long id) {
        return meals.findOwnedForUpdate(id,user.getId()).orElseThrow(()->notFound("Diary meal not found."));
    }

    private DiaryResponse.Meal detail(DiaryMeal meal) {
        return toResponse(meal, diaryItems.findByMealIdOrderByIdAsc(meal.getId()));
    }

    private DiaryResponse.Meal toResponse(DiaryMeal meal, List<DiaryItem> entries) {
        List<DiaryResponse.Item> responseItems = new ArrayList<>();
        for (DiaryItem entry : entries) {
            DiaryResponse.Nutrition value = new DiaryResponse.Nutrition(
                    entry.getCaloriesKcal(), entry.getProteinG(), entry.getCarbsG(), entry.getFatG());
            if (!value.complete()) value = null;
            Map<String, Object> snap = entry.getNutritionSnapshot() == null ? Map.of() : entry.getNutritionSnapshot();
            RecognitionItem rec = entry.getRecognitionItem();
            String imageUrl = (rec != null && rec.getSession() != null) ? rec.getSession().getImageUrl() : null;
            responseItems.add(new DiaryResponse.Item(entry.getId(),
                    entry.getFood() == null ? null : entry.getFood().getId(),
                    rec == null ? null : rec.getId(),
                    entry.getFoodNameSnapshot(), entry.getServingLabelSnapshot(),
                    entry.getPortionMultiplier(), entry.getConsumedGrams(), value,
                    value == null ? "UNAVAILABLE" : "CALCULATED", missingReasons(entry),
                    DiaryNutritionSnapshot.unverified(entry),
                    entry.getVariant() != null ? entry.getVariant().getId() : longValue(snap.get("variantId")),
                    stringValue(snap.get("variantName")), stringValue(snap.get("customVariantName")),
                    stringValue(snap.get("portionKey")), stringValue(snap.get("weightSource")),
                    stringValue(snap.get("foodName")),
                    imageUrl, rec == null ? null : rec.getBboxX(), rec == null ? null : rec.getBboxY(),
                    rec == null ? null : rec.getBboxWidth(), rec == null ? null : rec.getBboxHeight()));
        }
        DiaryResponse.Summary summary = NutritionSummary.of(responseItems.stream().map(DiaryResponse.Item::nutrition).toList(),
                responseItems.stream().anyMatch(DiaryResponse.Item::unverified));
        return new DiaryResponse.Meal(meal.getId(), meal.getMealType(), meal.getEatenAtUtc(),
                meal.getLocalMealDate(), meal.getSourceType(), meal.getNotes(), summary.total(), responseItems, summary);
    }

    private DiaryMeal ownedMeal(User user, Long id) {
        return meals.findByIdAndUserId(id, user.getId())
                .orElseThrow(() -> notFound("Diary meal not found."));
    }

    private void writeNutritionSnapshot(DiaryItem entry, Food food,
                                        BigDecimal grams, BigDecimal multiplier) {
        DiaryResponse.Nutrition nutrition = calculator.forGrams(food, grams);
        entry.setFoodNameSnapshot(food.getNameVi());
        entry.setServingLabelSnapshot(food.getStandardServingLabel());
        entry.setPortionMultiplier(multiplier);
        entry.setConsumedGrams(grams);
        entry.setNutritionSnapshot(DiaryNutritionSnapshot.capture(food));
        setNutrition(entry, nutrition);
    }

    private static void setNutrition(DiaryItem entry, DiaryResponse.Nutrition nutrition) {
        if (nutrition != null) {
            BigDecimal limit = new BigDecimal("99999999.99");
            if (nutrition.caloriesKcal().compareTo(limit) > 0 || nutrition.proteinG().compareTo(limit) > 0 ||
                    nutrition.carbsG().compareTo(limit) > 0 || nutrition.fatG().compareTo(limit) > 0)
                throw bad("Nutrition amount exceeds supported database range.");
        }
        entry.setCaloriesKcal(nutrition == null ? null : nutrition.caloriesKcal());
        entry.setProteinG(nutrition == null ? null : nutrition.proteinG());
        entry.setCarbsG(nutrition == null ? null : nutrition.carbsG());
        entry.setFatG(nutrition == null ? null : nutrition.fatG());
    }

    // ------------------------------------------------------------------ HITL (variant + portion)

    /** The user selection stored on the recognition item at review time (RecognitionService.confirm). */
    @SuppressWarnings("unchecked")
    static Map<String, Object> reviewedSelection(RecognitionItem recognition) {
        if (recognition == null || recognition.getDetectionMetadata() == null) return null;
        Object value = recognition.getDetectionMetadata().get("userSelection");
        return value instanceof Map<?, ?> map ? (Map<String, Object>) map : null;
    }

    /**
     * Returns a resolved HITL selection, or null when the item uses the legacy food-only path
     * (no variant/portion in the request and no reviewed selection on the recognition item).
     * Request fields win over the reviewed selection, field group by field group.
     */
    private CatalogSelectionResolver.Selection hitlSelection(Food food, RecognitionItem recognition,
                                                             CreateDiaryMealRequest.Item request) {
        Map<String, Object> reviewed = reviewedSelection(recognition);
        boolean requestHitl = request.hasHitlSelection();
        if (!requestHitl && reviewed == null) return null;
        requireResolver();
        boolean requestVariant = request.variantId() != null || request.customVariantName() != null;
        Long variantId = requestVariant ? request.variantId() : reviewed == null ? null : longValue(reviewed.get("variantId"));
        String custom = requestVariant ? request.customVariantName() : reviewed == null ? null : stringValue(reviewed.get("customVariantName"));
        String portionKey = request.portionKey();
        BigDecimal quantity = request.quantity();
        BigDecimal grams = request.consumedGrams();
        if (grams == null && (portionKey == null || portionKey.isBlank())) {
            if (request.portionMultiplier() != null) {
                portionKey = "MEDIUM";
                quantity = request.portionMultiplier();
            } else if (reviewed != null) {
                portionKey = stringValue(reviewed.get("portionKey"));
                quantity = DiaryNutritionSnapshot.decimal(reviewed, "quantity");
                if (portionKey == null && "USER_ENTERED".equals(reviewed.get("weightSource")))
                    grams = recognition.getEstimatedGrams();
            }
        }
        return resolver.select(food, variantId, custom, portionKey, quantity, grams);
    }

    /** HITL edit. Returns false when the request only touches legacy fields (handled by the old path). */
    private boolean updateHitlItem(DiaryItem item, UpdateDiaryItemRequest request) {
        boolean hasPortion = request.portionKey() != null && !request.portionKey().isBlank();
        if (request.variantId() == null && request.customVariantName() == null && !hasPortion) return false;
        requireResolver();
        Long currentFoodId = item.getFood() == null ? null : item.getFood().getId();
        Long currentVariantId = item.getVariant() == null ? null : item.getVariant().getId();
        boolean foodChanged = request.foodId() != null && !Objects.equals(request.foodId(), currentFoodId);
        boolean variantChanged = request.variantId() != null && !Objects.equals(request.variantId(), currentVariantId);
        Food food = foodChanged ? foods.findById(request.foodId()).orElseThrow(() -> notFound("Food not found."))
                : item.getFood();
        if (food == null) throw bad("This historical item has no catalog food; choose a food first.");
        requirePublished(food);
        Long variantId = request.variantId() != null ? request.variantId() : foodChanged ? null : currentVariantId;
        String custom = request.customVariantName() != null ? request.customVariantName()
                : (foodChanged || variantChanged) ? null : stringValue(DiaryNutritionSnapshot.basis(item).get("customVariantName"));
        BigDecimal grams = request.consumedGrams();
        if (grams == null && !hasPortion) grams = item.getConsumedGrams();
        CatalogSelectionResolver.Selection s = resolver.select(food, variantId, custom,
                hasPortion ? request.portionKey() : null, request.quantity(), grams);
        boolean identityChanged = foodChanged || variantChanged || request.customVariantName() != null;
        if (!identityChanged && !hasPortion && request.consumedGrams() == null) {
            return true; // same variant re-sent without a quantity change: nothing to update
        }
        if (identityChanged) {
            item.setFood(food);
            writeHitlSnapshot(item, s);
            return true;
        }
        // Same food/variant: only the quantity changes. The frozen nutrition basis is kept
        // (catalog updates never rewrite history); only portion metadata and grams change.
        Map<String, Object> basis = new java.util.LinkedHashMap<>(DiaryNutritionSnapshot.basis(item));
        basis.put("portionKey", s.portion() == null ? null : s.portion().getPortionKey().name());
        basis.put("portionLabel", s.portion() == null ? null : s.portion().getLabelVi());
        basis.put("portionGrams", s.portion() == null ? null : s.portion().getGrams());
        basis.put("quantity", s.quantity());
        basis.put("weightSource", s.weightSource().name());
        BigDecimal portion = s.portionMultiplier();
        validateStorageAmounts(s.grams(), portion);
        item.setNutritionSnapshot(basis);
        item.setConsumedGrams(s.grams());
        item.setPortionMultiplier(portion);
        if (s.portion() != null) item.setServingLabelSnapshot(s.portion().getLabelVi());
        setNutrition(item, DiaryNutritionSnapshot.calculate(basis, s.grams()));
        return true;
    }

    private void writeHitlSnapshot(DiaryItem entry, CatalogSelectionResolver.Selection s) {
        BigDecimal portion = s.portionMultiplier();
        validateStorageAmounts(s.grams(), portion);
        entry.setVariant(s.variant());
        entry.setFoodNameSnapshot(s.displayName());
        entry.setServingLabelSnapshot(s.portion() != null ? s.portion().getLabelVi() : s.food().getStandardServingLabel());
        entry.setPortionMultiplier(portion);
        entry.setConsumedGrams(s.grams());
        entry.setNutritionSnapshot(resolver.snapshot(s));
        setNutrition(entry, resolver.nutrition(s));
    }

    private void requireResolver() {
        if (resolver == null) throw new FoodApiException(HttpStatus.SERVICE_UNAVAILABLE, "Variant catalog is unavailable.");
    }

    static Long longValue(Object value) {
        if (value == null) return null;
        if (value instanceof Number n) return n.longValue();
        try { return Long.valueOf(value.toString()); } catch (NumberFormatException ex) { return null; }
    }

    static String stringValue(Object value) {
        return value == null ? null : value.toString();
    }

    private static List<String> missingReasons(DiaryItem entry) {
        List<String> reasons = new ArrayList<>();
        if (entry.getConsumedGrams() == null) reasons.add("QUANTITY_UNKNOWN");
        Map<String, Object> basis = DiaryNutritionSnapshot.basis(entry);
        if (Boolean.TRUE.equals(basis.get("isOtherVariant"))) reasons.add("CUSTOM_VARIANT");
        if (basis.get("calories") == null || basis.get("protein") == null ||
                basis.get("carbs") == null || basis.get("fat") == null) reasons.add("NUTRITION_PENDING");
        return reasons;
    }

    private static void requirePublished(Food food) {
        if (food.getCatalogStatus() != Food.CatalogStatus.PUBLISHED) {
            throw bad("Only published foods can be logged.");
        }
    }

    private BigDecimal calculateGrams(Food food, BigDecimal grams, BigDecimal multiplier) {
        BigDecimal answer = calculator.grams(food, grams, multiplier);
        if (answer == null) return null;
        if (answer.signum() <= 0) throw bad("Portion is too small to store in grams.");
        return answer.setScale(2, RoundingMode.HALF_UP);
    }

    private static void validateStorageAmounts(BigDecimal grams, BigDecimal portion) {
        if (grams != null) {
            if (grams.compareTo(NutritionCalculator.MIN_ITEM_GRAMS) < 0) {
                throw bad("Khối lượng phải lớn hơn hoặc bằng 0,01 g.");
            }
            if (grams.compareTo(NutritionCalculator.MAX_ITEM_GRAMS) > 0) {
                throw bad("Khối lượng không được vượt quá 5.000 g.");
            }
        }
        if (portion != null && (portion.signum() <= 0 || portion.compareTo(new BigDecimal("999999.999")) > 0)) {
            throw bad("Số khẩu phần không hợp lệ.");
        }
    }

    private ZoneId zone(User user) {
        String name = settings.findById(user.getId())
                .map(x -> x.getTimezoneName()).orElse("Asia/Ho_Chi_Minh");
        try { return ZoneId.of(name); }
        catch (DateTimeException | NullPointerException ex) {
            throw new FoodApiException(HttpStatus.CONFLICT, "Invalid user timezone setting.");
        }
    }

    private static LocalDateTime utc(OffsetDateTime timestamp) {
        return LocalDateTime.ofInstant(timestamp.toInstant(), ZoneOffset.UTC);
    }

    private static FoodApiException notFound(String message) {
        return new FoodApiException(HttpStatus.NOT_FOUND, message);
    }
    private static FoodApiException bad(String message) {
        return new FoodApiException(HttpStatus.BAD_REQUEST, message);
    }
}
