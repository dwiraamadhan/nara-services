package id.bni.nara.unit;

import id.bni.nara.common.exception.error.BusinessException;
import id.bni.nara.common.util.WibTimeUtil;
import id.bni.nara.module.gamification.model.dto.response.QuestItemDto;
import id.bni.nara.module.gamification.model.dto.response.VoucherItemDto;
import id.bni.nara.module.gamification.model.entity.RpgProfile;
import id.bni.nara.module.gamification.model.entity.UserQuest;
import id.bni.nara.module.gamification.model.entity.UserVoucher;
import id.bni.nara.module.gamification.repository.RpgProfileRepository;
import id.bni.nara.module.gamification.repository.UserBadgeRepository;
import id.bni.nara.module.gamification.repository.UserQuestRepository;
import id.bni.nara.module.gamification.repository.UserVoucherRepository;
import id.bni.nara.module.gamification.service.GamificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Quest period rules: when a quest may be accepted, when it pays out, and what the app is told. */
@ExtendWith(MockitoExtension.class)
class GamificationServiceUnitTest {

    @Mock
    private UserQuestRepository userQuestRepository;
    @Mock
    private UserBadgeRepository userBadgeRepository;
    @Mock
    private UserVoucherRepository userVoucherRepository;
    @Mock
    private RpgProfileRepository rpgProfileRepository;

    private GamificationService service;
    private OffsetDateTime now;

    @BeforeEach
    void setUp() {
        service = new GamificationService(userQuestRepository, userBadgeRepository, userVoucherRepository,
                rpgProfileRepository, new ObjectMapper());
        now = WibTimeUtil.nowWib();
    }

    @Test
    void spendCapCannotBeClaimedRightAfterAccepting() {
        UserQuest quest = spendCap("ACTIVE", 0, 300_000, now.minusDays(1), now.plusDays(6));
        when(userQuestRepository.findByIdAndUserIdForUpdate("q1", "usr_01")).thenReturn(Optional.of(quest));

        assertThatThrownBy(() -> service.claimQuestReward("usr_01", "q1"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("setelah periodenya berakhir");
        assertThat(quest.getStatus()).isEqualTo("ACTIVE");
        verify(userVoucherRepository, never()).saveAndFlush(any());
    }

    @Test
    void spendCapPaysOutAfterThePeriodWhenTheWholePeriodStayedUnderTheCap() {
        UserQuest quest = spendCap("ACTIVE", 120_000, 300_000, now.minusDays(8), now.minusHours(1));
        when(userQuestRepository.findByIdAndUserIdForUpdate("q1", "usr_01")).thenReturn(Optional.of(quest));
        when(userQuestRepository.sumSpendInWindow(eq("usr_01"), eq("FOOD_BEVERAGE"), any(), eq(quest.getExpiresAt())))
                .thenReturn(BigDecimal.valueOf(150_000));
        RpgProfile profile = new RpgProfile();
        profile.setUserId("usr_01");
        when(rpgProfileRepository.findByUserIdForUpdate("usr_01")).thenReturn(Optional.of(profile));

        service.claimQuestReward("usr_01", "q1");

        assertThat(quest.getStatus()).isEqualTo("CLAIMED");
        assertThat(quest.getCurrentSpend()).isEqualByComparingTo("150000");
        assertThat(profile.getXp()).isEqualTo(150);
        verify(userVoucherRepository).saveAndFlush(any(UserVoucher.class));
    }

    @Test
    void spendCapIsRejectedWhenTheLedgerShowsTheCapWasBrokenBeforeAccepting() {
        // Tracked only Rp50rb since accepting late, but the period's ledger shows Rp350rb.
        UserQuest quest = spendCap("ACTIVE", 50_000, 300_000, now.minusDays(8), now.minusHours(1));
        when(userQuestRepository.findByIdAndUserIdForUpdate("q1", "usr_01")).thenReturn(Optional.of(quest));
        when(userQuestRepository.sumSpendInWindow(any(), any(), any(), any())).thenReturn(BigDecimal.valueOf(350_000));

        assertThatThrownBy(() -> service.claimQuestReward("usr_01", "q1"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("melebihi batas");
        verify(userVoucherRepository, never()).saveAndFlush(any());
    }

    @Test
    void acceptingCountsSpendingSincePublishSoAcceptingLateDoesNotHelp() {
        UserQuest quest = spendCap("OFFERED", 0, 300_000, now.minusDays(6), now.plusDays(1));
        when(userQuestRepository.findByIdAndUserIdForUpdate("q1", "usr_01")).thenReturn(Optional.of(quest));
        when(userQuestRepository.sumSpendInWindow(eq("usr_01"), eq("FOOD_BEVERAGE"), eq(quest.getCreatedAt()), any()))
                .thenReturn(BigDecimal.valueOf(280_000));
        when(userQuestRepository.findByUserIdOrderByCreatedAtAsc("usr_01")).thenReturn(List.of(quest));

        service.acceptQuest("usr_01", "q1");

        assertThat(quest.getStatus()).isEqualTo("ACTIVE");
        assertThat(quest.getCurrentSpend()).isEqualByComparingTo("280000");
    }

    @Test
    void acceptingNeverLowersProgressAlreadyStored() {
        UserQuest quest = spendCap("OFFERED", 185_000, 300_000, now.minusDays(1), now.plusDays(6));
        when(userQuestRepository.findByIdAndUserIdForUpdate("q1", "usr_01")).thenReturn(Optional.of(quest));
        when(userQuestRepository.sumSpendInWindow(any(), any(), any(), any())).thenReturn(BigDecimal.ZERO);
        when(userQuestRepository.findByUserIdOrderByCreatedAtAsc("usr_01")).thenReturn(List.of(quest));

        service.acceptQuest("usr_01", "q1");

        assertThat(quest.getCurrentSpend()).isEqualByComparingTo("185000");
    }

    @Test
    void expiredQuestCannotBeAccepted() {
        UserQuest quest = spendCap("OFFERED", 0, 300_000, now.minusDays(8), now.minusMinutes(1));
        when(userQuestRepository.findByIdAndUserIdForUpdate("q1", "usr_01")).thenReturn(Optional.of(quest));

        assertThatThrownBy(() -> service.acceptQuest("usr_01", "q1"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("sudah berakhir");
        assertThat(quest.getStatus()).isEqualTo("OFFERED");
    }

    @Test
    void finishedActionCountQuestCanStillBeClaimedAfterExpiry() {
        UserQuest quest = actionCount("COMPLETED", 3, 3, now.minusDays(1));
        when(userQuestRepository.findByIdAndUserIdForUpdate("q2", "usr_01")).thenReturn(Optional.of(quest));

        service.claimQuestReward("usr_01", "q2");

        assertThat(quest.getStatus()).isEqualTo("CLAIMED");
    }

    @Test
    void unfinishedActionCountQuestIsRejected() {
        UserQuest quest = actionCount("ACTIVE", 1, 3, now.plusDays(3));
        when(userQuestRepository.findByIdAndUserIdForUpdate("q2", "usr_01")).thenReturn(Optional.of(quest));

        assertThatThrownBy(() -> service.claimQuestReward("usr_01", "q2"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("(1/3)");
    }

    @Test
    void appIsToldWhichQuestsAreClaimableAndWhichAreOver() {
        UserQuest running = spendCap("ACTIVE", 0, 300_000, now.minusDays(1), now.plusDays(6));
        running.setId("running");
        UserQuest periodOver = spendCap("ACTIVE", 100_000, 300_000, now.minusDays(8), now.minusHours(1));
        periodOver.setId("periodOver");
        UserQuest missed = spendCap("OFFERED", 0, 300_000, now.minusDays(8), now.minusHours(1));
        missed.setId("missed");
        UserQuest overCap = spendCap("ACTIVE", 400_000, 300_000, now.minusDays(8), now.minusHours(1));
        overCap.setId("overCap");
        UserQuest stamps = actionCount("COMPLETED", 3, 3, now.minusDays(1));
        when(userQuestRepository.findByUserIdOrderByCreatedAtAsc("usr_01"))
                .thenReturn(List.of(running, periodOver, missed, overCap, stamps));

        List<QuestItemDto> quests = service.loadQuests("usr_01");

        assertThat(quests).extracting(QuestItemDto::id, QuestItemDto::status, QuestItemDto::claimable)
                .containsExactly(
                        tuple("running", "ACTIVE", false),
                        tuple("periodOver", "ACTIVE", true),
                        tuple("missed", "EXPIRED", false),
                        tuple("overCap", "EXPIRED", false),
                        tuple("q2", "COMPLETED", true)
                );
    }

    @Test
    void expiredVoucherCannotBeRedeemedAndIsShownAsExpired() {
        UserVoucher voucher = new UserVoucher();
        voucher.setId("v1");
        voucher.setUserId("usr_01");
        voucher.setStatus("AVAILABLE");
        voucher.setDiscountAmount(BigDecimal.valueOf(25_000));
        voucher.setExpiresAt(now.minusDays(1));
        when(userVoucherRepository.findByIdAndUserIdForUpdate("v1", "usr_01")).thenReturn(Optional.of(voucher));
        when(userVoucherRepository.findByUserIdOrderByCreatedAtDesc("usr_01")).thenReturn(List.of(voucher));

        assertThatThrownBy(() -> service.redeemVoucher("usr_01", "v1"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("kedaluwarsa");
        assertThat(voucher.getStatus()).isEqualTo("AVAILABLE");
        assertThat(service.getRewardsWallet("usr_01").vouchers())
                .extracting(VoucherItemDto::status)
                .containsExactly("EXPIRED");
    }

    private static UserQuest spendCap(String status, long spend, long limit,
                                      OffsetDateTime createdAt, OffsetDateTime expiresAt) {
        UserQuest quest = new UserQuest();
        quest.setId("q1");
        quest.setUserId("usr_01");
        quest.setQuestType("SPEND_CAP");
        quest.setCategoryCode("FOOD_BEVERAGE");
        quest.setTitle("Hemat makan");
        quest.setStatus(status);
        quest.setCurrentSpend(BigDecimal.valueOf(spend));
        quest.setTargetLimit(BigDecimal.valueOf(limit));
        quest.setRewardVoucherTitle("Voucher 25rb");
        quest.setRewardDiscountAmount(BigDecimal.valueOf(25_000));
        quest.setCreatedAt(createdAt);
        quest.setExpiresAt(expiresAt);
        return quest;
    }

    private static UserQuest actionCount(String status, int current, int target, OffsetDateTime expiresAt) {
        UserQuest quest = new UserQuest();
        quest.setId("q2");
        quest.setUserId("usr_01");
        quest.setQuestType("ACTION_COUNT");
        quest.setCategoryCode("ALL");
        quest.setTitle("3 aktivitas");
        quest.setStatus(status);
        quest.setCurrentCount(current);
        quest.setTargetCount(target);
        quest.setRewardVoucherTitle("Voucher 20rb");
        quest.setRewardDiscountAmount(BigDecimal.valueOf(20_000));
        quest.setCreatedAt(expiresAt.minusDays(7));
        quest.setExpiresAt(expiresAt);
        return quest;
    }
}
