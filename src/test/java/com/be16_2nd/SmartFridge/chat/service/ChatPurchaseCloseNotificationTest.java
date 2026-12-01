package com.be16_2nd.SmartFridge.chat.service;

import com.be16_2nd.SmartFridge.chat.repository.PurchasePostRepository;
import com.be16_2nd.SmartFridge.fridge.dto.FridgeCreateDto;
import com.be16_2nd.SmartFridge.fridge.repository.FridgeRepository;
import com.be16_2nd.SmartFridge.fridge.service.FridgeService;
import com.be16_2nd.SmartFridge.member.domain.Member;
import com.be16_2nd.SmartFridge.member.domain.SocialType;
import com.be16_2nd.SmartFridge.member.repository.MemberRepository;
import com.be16_2nd.SmartFridge.member.service.MemberService;
import com.be16_2nd.SmartFridge.notification.domain.Notification;
import com.be16_2nd.SmartFridge.notification.domain.NotificationType;
import com.be16_2nd.SmartFridge.notification.repository.NotificationRepository;
import com.be16_2nd.SmartFridge.post.service.PostService;
import com.be16_2nd.SmartFridge.support.PurchaseRoomFixture;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

// 공동구매 완료 시 참여자 종료 알림
@SpringBootTest
@Transactional
class ChatPurchaseCloseNotificationTest {

    @Autowired MemberService memberService;
    @Autowired MemberRepository memberRepository;
    @Autowired FridgeService fridgeService;
    @Autowired FridgeRepository fridgeRepository;
    @Autowired ChatService chatService;
    @Autowired PostService postService;
    @Autowired PurchasePostRepository purchasePostRepository;
    @Autowired NotificationRepository notificationRepository;

    Long purchaseRoomId;

    @BeforeEach
    void setUp() {
        memberService.socialLogin(SocialType.GOOGLE, "c-m", "manager@close.com", true, "관리자", null);
        memberService.socialLogin(SocialType.GOOGLE, "c-a", "a@close.com", true, "방장", null);
        memberService.socialLogin(SocialType.GOOGLE, "c-b", "b@close.com", true, "참여자B", null);
        memberService.socialLogin(SocialType.GOOGLE, "c-c", "c@close.com", true, "참여자C", null);
        memberService.socialLogin(SocialType.GOOGLE, "c-d", "d@close.com", true, "미참여D", null);

        login("manager@close.com");
        Long fridgeId = fridgeService.create(FridgeCreateDto.builder().fridgeName("종료알림냉장고").build()).getFridgeId();
        String inviteCode = fridgeRepository.findById(fridgeId).orElseThrow().getInviteCode();
        for (String email : List.of("a@close.com", "b@close.com", "c@close.com", "d@close.com")) {
            login(email);
            fridgeService.joinFridge(inviteCode);
        }

        login("a@close.com");
        purchaseRoomId = PurchaseRoomFixture.openRoom(postService, purchasePostRepository, fridgeId, "계란 공구", 5);
        login("b@close.com");
        chatService.addParticipantToPurchaseChat(purchaseRoomId);
        login("c@close.com");
        chatService.addParticipantToPurchaseChat(purchaseRoomId);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void 공동구매를_완료하면_방장을_제외한_참여자에게만_종료_알림이_간다() {
        login("a@close.com");
        chatService.completePurchase(purchaseRoomId);

        assertThat(closedNotifications("b@close.com")).hasSize(1);
        assertThat(closedNotifications("c@close.com")).hasSize(1);
        assertThat(closedNotifications("a@close.com")).isEmpty();
        assertThat(closedNotifications("d@close.com")).isEmpty();

        Notification notification = closedNotifications("b@close.com").get(0);
        assertThat(notification.getContent()).isEqualTo("'계란 공구' 채팅방이 종료되었습니다.");
        assertThat(notification.getTargetId()).isEqualTo(purchaseRoomId);
    }

    @Test
    void 이미_완료된_공동구매를_다시_완료해도_알림이_중복되지_않는다() {
        login("a@close.com");
        chatService.completePurchase(purchaseRoomId);
        chatService.completePurchase(purchaseRoomId);

        assertThat(closedNotifications("b@close.com")).hasSize(1);
    }

    private List<Notification> closedNotifications(String email) {
        return notificationRepository.findByReceiverOrderByIsReadAscCreatedTimeDesc(member(email)).stream()
                .filter(n -> n.getNotificationType() == NotificationType.ROOM_CLOSED)
                .toList();
    }

    private Member member(String email) {
        return memberRepository.findByEmail(email).orElseThrow();
    }

    private void login(String email) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(member(email).getId().toString(), null, List.of()));
    }
}
