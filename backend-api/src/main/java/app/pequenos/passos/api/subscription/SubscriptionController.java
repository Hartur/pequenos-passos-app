package app.pequenos.passos.api.subscription;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;

@SecurityRequirement(name = "BearerAuth")
@RestController
@RequestMapping("/api/v1/me")
public class SubscriptionController {
    private final SubscriptionService subscriptionService;

    public SubscriptionController(SubscriptionService subscriptionService) {
        this.subscriptionService = subscriptionService;
    }

    @GetMapping("/subscription")
    public SubscriptionService.SubscriptionResponse getSubscription(@AuthenticationPrincipal UUID accountId) {
        return subscriptionService.getSubscription(accountId);
    }

    @PostMapping("/subscription")
    public SubscriptionService.SubscriptionResponse subscribe(@AuthenticationPrincipal UUID accountId) {
        return subscriptionService.subscribe(accountId);
    }

    @PostMapping("/subscription/cancel")
    public SubscriptionService.SubscriptionResponse cancel(@AuthenticationPrincipal UUID accountId) {
        return subscriptionService.cancel(accountId);
    }

    @PostMapping("/subscription/resume")
    public SubscriptionService.SubscriptionResponse resume(@AuthenticationPrincipal UUID accountId) {
        return subscriptionService.resume(accountId);
    }

    @GetMapping("/active-habit")
    public SubscriptionService.ActiveHabitChoiceResponse getActiveHabitChoice(
            @AuthenticationPrincipal UUID accountId) {
        return subscriptionService.getActiveHabitChoice(accountId);
    }

    @PostMapping("/active-habit")
    public ResponseEntity<Void> chooseActiveHabit(@AuthenticationPrincipal UUID accountId,
            @Valid @RequestBody ActiveHabitChoiceRequest request) {
        subscriptionService.chooseActiveHabit(accountId, request.habitId());
        return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
    }

    public record ActiveHabitChoiceRequest(@NotNull UUID habitId) { }
}
