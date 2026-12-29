package com.naneozim.carriage.api;

import com.naneozim.carriage.application.CarriageCheck;
import com.naneozim.carriage.application.CarriageCheck.Draft;
import com.naneozim.carriage.application.CarriageCheck.Validation;
import com.naneozim.carriage.application.ConditionField;
import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.common.security.LoginUser;
import com.naneozim.item.api.ItemConditions;
import com.naneozim.item.domain.ItemLocation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.ArrayList;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** 저장 전 짐 확인(S25). 아무것도 저장하지 않는다. */
@RestController
class ItemValidationController {

  private final CarriageCheck check;

  ItemValidationController(CarriageCheck check) {
    this.check = check;
  }

  /** openapi ItemValidationsRequest. */
  record ItemValidationsRequest(
      @NotNull @Size(min = 1, max = 20) List<@NotNull @Valid ItemValidationRow> rows) {}

  /** openapi ItemValidationRow. 이름 길이는 서비스가 본다. PostgreSQL은 NUL이 든 문자열을 받지 않는다. */
  record ItemValidationRow(
      @NotNull @Size(min = 1, max = 40) String clientRowId,
      @NotNull @Pattern(regexp = "[^\\x00]*") String name,
      Long catalogItemId,
      @NotNull @Min(1) Integer quantity,
      Long excludeItemId,
      ItemLocation location,
      @Valid ItemConditions conditions) {}

  /** openapi ItemValidationsResponse. */
  record ItemValidationsResponse(List<ItemValidation> rows) {}

  /** openapi ItemValidation. */
  record ItemValidation(
      String clientRowId,
      boolean savable,
      CarriageByLocation carriage,
      List<String> findings,
      List<ItemLocation> allowedLocations,
      List<ConditionField> conditionFields,
      List<ConditionField> requiredFields,
      Integer ruleVersion,
      ItemLocation defaultLocation) {}

  @PostMapping("/trips/{tripId}/item-validations")
  ItemValidationsResponse validate(
      @AuthenticationPrincipal LoginUser user,
      @PathVariable long tripId,
      @Valid @RequestBody ItemValidationsRequest body) {
    List<ItemValidationRow> rows = body.rows();
    if (rows.stream().map(ItemValidationRow::clientRowId).distinct().count() != rows.size()) {
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    }
    List<Validation> found =
        check.validate(
            tripId,
            user.userId(),
            rows.stream()
                .map(
                    r ->
                        new Draft(
                            r.name(),
                            r.catalogItemId(),
                            r.quantity(),
                            r.excludeItemId(),
                            r.location(),
                            ItemConditions.values(r.conditions())))
                .toList());
    List<ItemValidation> result = new ArrayList<>();
    for (int i = 0; i < rows.size(); i++) {
      Validation v = found.get(i);
      result.add(
          new ItemValidation(
              rows.get(i).clientRowId(),
              v.savable(),
              CarriageByLocation.of(v.carriage()),
              v.findings(),
              v.allowedLocations(),
              v.conditionFields(),
              v.requiredFields(),
              v.ruleVersion(),
              v.defaultLocation()));
    }
    return new ItemValidationsResponse(result);
  }
}
