package com.be16_2nd.SmartFridge.chat.service;

import com.be16_2nd.SmartFridge.common.auth.AuthMember;
import com.be16_2nd.SmartFridge.chat.domain.*;
import com.be16_2nd.SmartFridge.chat.dto.*;
import com.be16_2nd.SmartFridge.chat.repository.*;
import com.be16_2nd.SmartFridge.chat.service.Validator.ChatRoomParticipantValidator;
import com.be16_2nd.SmartFridge.common.service.FridgeAccessValidator;
import com.be16_2nd.SmartFridge.fridge.domain.Fridge;
import com.be16_2nd.SmartFridge.fridge.domain.Type;
import com.be16_2nd.SmartFridge.fridge.repository.FridgeMemberRepository;
import com.be16_2nd.SmartFridge.fridge.repository.FridgeRepository;
import com.be16_2nd.SmartFridge.member.domain.Member;
import com.be16_2nd.SmartFridge.member.repository.MemberRepository;
import com.be16_2nd.SmartFridge.notification.domain.NotificationType;
import com.be16_2nd.SmartFridge.notification.service.NotificationService;
import com.be16_2nd.SmartFridge.post.domain.Post;
import com.be16_2nd.SmartFridge.post.repository.PostRepository;
import com.be16_2nd.SmartFridge.post.service.PostImageService;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.*;

/*
* 채팅 서비스
*/

@Slf4j
@RequiredArgsConstructor
@Service
@Transactional
public class ChatService {

    private final MemberRepository memberRepository;
    private final ChatRoomRepository chatRoomRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final ChatParticipantRepository chatParticipantRepository;
    private final PurchasePostRepository purchasePostRepository;
    private final FridgeRepository fridgeRepository;
    private final FridgeMemberRepository fridgeMemberRepository;
    private final ChatImageService chatImageService;
    private final ChatRoomParticipantValidator chatRoomParticipantValidator;
    private final FridgeAccessValidator fridgeAccessValidator;
    private final ManagerChatRoomLifecycle managerChatRoomLifecycle;
    private final NotificationService notificationService;
    private final ChatPresence chatPresence;
    private final PostRepository postRepository;
    private final PostImageService postImageService;
    private final ApplicationEventPublisher eventPublisher;
    private final ChatImageCleanup chatImageCleanup;

    // 메시지 저장 (1대1 / 공동구매 공통)
    // senderId 는 인증된 세션 사용자여야 한다 (클라이언트가 보낸 값 사용 금지)
    public ChatMessage saveMessage(Long roomId, ChatRoomType chatRoomType, UUID senderId, ChatMessageDto chatMessageDto) {
        // 방 행을 먼저 배타 잠금으로 잡아 같은 방의 메시지 저장을 한 건씩 처리한다
        // 잠그지 않으면 메시지 INSERT(FK 확인)가 방 행에 공유 잠금을 잡고, 이어지는 last_message_at UPDATE가
        // 배타 잠금으로 올리려다 동시에 보낸 다른 트랜잭션과 서로 기다려 교착 상태(1213)로 메시지가 사라진다
        // (잠금이 이 트랜잭션의 첫 조회여야 이후 조회가 앞선 메시지의 읽음 커서를 본다)
        ChatRoom chatRoom = chatRoomRepository.findByIdAndTypeForUpdate(roomId, chatRoomType)
                .orElseThrow(() -> new EntityNotFoundException("room cannot find"));
        Member sender = chatRoomParticipantValidator.validateParticipant(senderId, roomId, chatRoomType).getMember();

        List<String> imageUrls = Optional.ofNullable(chatMessageDto.getImageUrls()).orElse(List.of());
        validateContents(chatMessageDto.getMessage(), imageUrls);
        // 이 채팅방에 업로드된 이미지만 허용 (외부 URL 끼워 넣기 차단)
        chatImageService.validateImageUrls(chatRoomType, roomId, imageUrls);
        ChatMessage chatMessage = ChatMessage.builder()
                .chatRoom(chatRoom)
                .sender(sender)
                .messageType(imageUrls.isEmpty() ? MessageType.TEXT : MessageType.IMAGE)
                .contents(chatMessageDto.getMessage())
                .build();
        imageUrls.forEach(chatMessage::addImage);
        chatMessageRepository.save(chatMessage);
        chatRoom.updateLastMessageAt(chatMessage.getCreatedTime());

        // 보낸 사람과, 지금 채팅방을 보고 있는 참여자는 읽음 처리
        Set<UUID> online = chatPresence.onlineMemberIds(chatRoomType, roomId);
        for (ChatParticipant participant : chatRoom.getParticipants()) {
            UUID memberId = participant.getMember().getId();
            if (memberId.equals(sender.getId()) || online.contains(memberId)) {
                participant.readUpTo(chatMessage.getId());
            }
        }
        return chatMessage;
    }

    // 글도 이미지도 없는 빈 메시지, 너무 긴 메시지는 거부
    private static void validateContents(String contents, List<String> imageUrls) {
        if ((contents == null || contents.isBlank()) && imageUrls.isEmpty()) {
            throw new IllegalArgumentException("빈 메시지는 보낼 수 없습니다.");
        }
        if (contents != null && contents.length() > ChatMessage.MAX_CONTENTS_LENGTH) {
            throw new IllegalArgumentException("메시지는 " + ChatMessage.MAX_CONTENTS_LENGTH + "자까지 보낼 수 있습니다.");
        }
    }

    // 알림 받을 사람 = 보낸 사람과 지금 채팅방을 보고 있는 참여자를 제외한 참여자
    // (보고 있는 사람은 메시지를 바로 받고 읽음 처리되므로 알림·배지가 필요 없다)
    public ChatMessageReceiversDto findNotificationReceivers(ChatMessage chatMessage) {
        UUID senderId = chatMessage.getSender().getId();
        ChatRoom chatRoom = chatMessage.getChatRoom();
        Set<UUID> online = chatPresence.onlineMemberIds(chatRoom.getType(), chatRoom.getId());
        List<UUID> receiverIds = chatRoom.getParticipants().stream()
                .map(p -> p.getMember().getId())
                .filter(memberId -> !memberId.equals(senderId) && !online.contains(memberId))
                .toList();
        return new ChatMessageReceiversDto(chatMessage, senderId, receiverIds);
    }

    // 내 채팅방 목록 조회
    public List<MyChatListResDto> getMyChatRooms(Long fridgeId){
        fridgeAccessValidator.validate(fridgeId);
        Member member = currentMember();
        Fridge fridge = fridgeRepository.findById(fridgeId).orElseThrow(()->new EntityNotFoundException("fridge not found"));

        List<MyChatListResDto> chatListResDtos = new ArrayList<>();

        // 관리자 채팅 방
        ChatRoom managerChatRoom = managerChatRoomLifecycle.findManagerChatRoom(fridge, member)
                .orElseThrow(()->new EntityNotFoundException("manager chat room not found"));
        chatListResDtos.add(MyChatListResDto.builder()
                .roomId(managerChatRoom.getId())
                .roomName("관리자와의 채팅")
                .unReadCount(managerChatRoomLifecycle.countUnread(managerChatRoom, member))
                .isManager(fridgeMemberRepository.findByFridgeAndMember(fridge, member).orElseThrow(()->new EntityNotFoundException("member not found")).getType().equals(Type.MANAGER))
                .build());

        // 공동 구매 채팅방 (방 수와 상관없이 쿼리 3번: 목록, 참여자 수, 안 읽은 수)
        List<ChatParticipant> chatParticipants = chatParticipantRepository.findMyPurchaseParticipations(member, fridge);
        List<Long> roomIds = chatParticipants.stream().map(p -> p.getChatRoom().getId()).toList();
        Map<Long, Long> participantCounts = participantCounts(roomIds);
        Map<Long, Long> unreadCounts = roomIds.isEmpty() ? Map.of()
                : RoomCount.toMap(chatMessageRepository.countUnreadByRoomIds(member.getId(), roomIds));
        for(ChatParticipant chatParticipant : chatParticipants){
            ChatRoom chatRoom = chatParticipant.getChatRoom();
            PurchasePost post = chatRoom.getPurchasePost();
            chatListResDtos.add(MyChatListResDto.builder()
                    .roomId(chatRoom.getId())
                    .userName(post.getCreator().getName())
                    .currentParticipants(participantCounts.getOrDefault(chatRoom.getId(), 0L).intValue())
                    .maxParticipants(post.getMaxParticipants())
                    .roomName(post.getTitle())
                    .unReadCount(unreadCounts.getOrDefault(chatRoom.getId(), 0L))
                    .isCreator(post.getCreator().getId().equals(member.getId()))
                    .joinStatus(post.getJoinStatus().toString())
                    .build());
        }
        return chatListResDtos;
    }

    // 나의 채팅메시지 내역 조회
    public Page<ChatMessageDto> getChatHistory(ChatRoomType chatRoomType, Long roomId, Pageable pageable) {
        Member member = currentMember();
        ChatRoom chatRoom = getRoom(roomId, chatRoomType);

        // 관리자는 1대1 채팅 내역을 getManagerChatHistory 로 조회
        if (chatRoomType == ChatRoomType.MANAGER
                && fridgeMemberRepository.findByFridgeAndMember(chatRoom.getFridge(), member)
                    .orElseThrow(()->new EntityNotFoundException("fridge member not found")).getType().equals(Type.MANAGER)) {
            throw new IllegalArgumentException("잘못된 접근입니다.");
        }
        chatRoomParticipantValidator.validateParticipant(member.getId(), roomId, chatRoomType);

        return chatMessageRepository.findByChatRoom(chatRoom, pageable).map(ChatMessageDto::fromEntity);
    }

    // 관리자가 다른 유저의 채팅방 내역
    public Page<ChatMessageDto> getManagerChatHistory(Long roomId, Pageable pageable) {
        Member member = currentMember();
        ChatRoom chatRoom = getRoom(roomId, ChatRoomType.MANAGER);

        if (!fridgeMemberRepository.findByFridgeAndMember(chatRoom.getFridge(), member)
                .orElseThrow(() -> new EntityNotFoundException("fridge member not found")).getType().equals(Type.MANAGER)) {
            throw new IllegalArgumentException("잘못된 접근입니다.");
        }

        UUID receiverId = chatRoom.getParticipants().stream()
                .filter(p -> p.getRole() == ParticipantRole.MEMBER)
                .map(p -> p.getMember().getId())
                .findFirst()
                .orElse(null);

        return chatMessageRepository.findByChatRoom(chatRoom, pageable).map(chatMessage -> {
            ChatMessageDto dto = ChatMessageDto.fromEntity(chatMessage);
            dto.setReceiverId(receiverId);
            return dto;
        });
    }

    // 메시지 읽음 처리: 읽음 커서를 방의 마지막 메시지로 이동
    public void messageRead(Long roomId, ChatRoomType chatRoomType){
        Member member = currentMember();
        ChatRoom chatRoom = getRoom(roomId, chatRoomType);
        chatParticipantRepository.findByChatRoomAndMember(chatRoom, member)
                .ifPresent(p -> p.readUpTo(chatMessageRepository.findLastMessageId(roomId)));
    }

    // 게시판 공동구매 글에 채팅방을 연다 (게시판 글 작성 / 채팅방 생성 공통). 권한 확인은 호출하는 쪽에서 한다
    public Long openPurchaseRoom(Member creator, Fridge fridge, Post post, Integer maxParticipants, String productUrl) {
        ChatRoom chatRoom = ChatRoom.builder()
                .type(ChatRoomType.PURCHASE)
                .fridge(fridge)
                .build();
        chatRoom.attachPurchasePost(PurchasePost.builder()
                .chatRoom(chatRoom)
                .post(post)
                .creator(creator)
                .title(post.getTitle())
                .maxParticipants(maxParticipants)
                .productUrl(productUrl)
                .build());
        // 개설자를 채팅 참여자로 추가
        chatRoom.addParticipant(creator, ParticipantRole.MEMBER);
        chatRoomRepository.save(chatRoom);

        return chatRoom.getId();
    }

    // 공동 구매 채팅방에 참여자 추가
    public void addParticipantToPurchaseChat(Long roomId){
        // 방 행을 잠가서 동시에 참여해도 정원 확인과 추가가 한 명씩 처리되게 한다
        // (잠금이 이 트랜잭션의 첫 조회여야 이후 조회가 앞선 참여 결과를 본다)
        ChatRoom chatRoom = chatRoomRepository.findByIdAndTypeForUpdate(roomId, ChatRoomType.PURCHASE)
                .orElseThrow(() -> new EntityNotFoundException("room cannot find"));
        Member member = currentMember();

        // 해당 냉장고 참여자인지 확인
        fridgeAccessValidator.validate(chatRoom.getFridge().getId());

        // 이미 참여자면 무시
        if (chatParticipantRepository.findByChatRoomAndMember(chatRoom, member).isPresent()) {
            return;
        }
        PurchasePost post = chatRoom.getPurchasePost();
        if (post.getJoinStatus() != JoinStatus.OPEN || !post.getIsActive()) {
            throw new IllegalArgumentException("모집이 끝난 공동구매입니다");
        }
        if (post.isFull()) {
            throw new IllegalArgumentException("정원이 초과되었습니다");
        }

        // 참여 전 메시지는 읽은 것으로 처리
        chatRoom.addParticipant(member, ParticipantRole.MEMBER)
                .readUpTo(chatMessageRepository.findLastMessageId(roomId));

        // 정원이 다 찬 경우 개설자에게만 알림
        if (post.isFull()) {
            notificationService.create(post.getCreator(), NotificationType.ROOM_FULL, post);
        }
    }

    // 공동 구매 채팅방 나가기
    public void leavePurchaseChatRoom(Long roomId){
        ChatRoom chatRoom = getRoom(roomId, ChatRoomType.PURCHASE);
        Member member = currentMember();

        // 해당 냉장고 참여자인지 확인
        fridgeAccessValidator.validate(chatRoom.getFridge().getId());

        ChatParticipant chatParticipant = chatParticipantRepository.findByChatRoomAndMember(chatRoom, member)
                .orElseThrow(()->new EntityNotFoundException("채팅방 참여자가 아닙니다"));
        leaveRoom(chatRoom, chatParticipant);
    }

    // 냉장고에서 내보낼 시 해당 냉장고의 공동구매 채팅방에서 모두 나가기
    public void leaveForcePurchaseChatRoom(Long fridgeId, UUID memberId){
        Fridge fridge = fridgeRepository.findById(fridgeId).orElseThrow(()->new EntityNotFoundException("fridge not found"));

        // 권한 체크
        Member manager = currentMember();
        if(!fridgeMemberRepository.findByFridgeAndMember(fridge, manager).orElseThrow(()->new EntityNotFoundException("")).getType().equals(Type.MANAGER)){
            throw new AccessDeniedException("MANAGER만 가능합니다");
        }

        Member member = memberRepository.findById(memberId).orElseThrow(() -> new EntityNotFoundException("member not found"));
        leaveAllPurchaseChatRooms(fridge, member);
    }

    // 냉장고를 떠나는 회원을 그 냉장고의 공동구매 채팅방에서 모두 내보낸다 (방장이면 방 삭제)
    // 권한 확인은 호출하는 쪽(냉장고 나가기 / 강퇴)에서 한다
    public void leaveAllPurchaseChatRooms(Fridge fridge, Member member) {
        for (ChatParticipant chatParticipant : chatParticipantRepository.findByMemberAndChatRoomFridgeAndChatRoomType(member, fridge, ChatRoomType.PURCHASE)) {
            leaveRoom(chatParticipant.getChatRoom(), chatParticipant);
        }
    }

    // 방장이 나가면 채팅방과 게시판 공동구매 글을 삭제(하드), 아니면 참여자만 제거
    // (방이 삭제되면 그 방으로는 메시지를 보낼 수 없으므로 구독은 따로 끊지 않는다)
    private void leaveRoom(ChatRoom chatRoom, ChatParticipant chatParticipant) {
        PurchasePost purchasePost = chatRoom.getPurchasePost();
        if (purchasePost.getCreator().getId().equals(chatParticipant.getMember().getId())) {
            // 게시글 연결을 먼저 끊고 지운다 (지운 게시글을 purchase_post 가 계속 가리키면 flush 때 오류). 댓글·좋아요·이미지는 cascade
            Post post = purchasePost.getPost();
            if (post != null) {
                purchasePost.detachPost();
                post.getImages().forEach(image -> postImageService.deleteImage(image.getImageUrl()));
                postRepository.delete(post);
            }
            chatImageCleanup.beforeRoomDeleted(chatRoom.getId());
            chatRoom.getFridge().getChatRooms().remove(chatRoom);
            chatRoomRepository.delete(chatRoom);
        } else {
            chatRoom.getParticipants().remove(chatParticipant);
            // 이미 맺은 구독으로 이후 메시지를 받지 않도록 커밋 뒤 구독을 끊는다
            eventPublisher.publishEvent(new ChatSubscriptionRevoked(
                    ChatRoomType.PURCHASE, chatRoom.getId(), chatParticipant.getMember().getId()));
        }
    }

    // 채팅 메시지 사진 저장
    public List<String> uploadImages(Long roomId, ChatRoomType chatRoomType, List<MultipartFile> files){
        Member member = currentMember();
        chatRoomParticipantValidator.validateParticipant(member.getId(), roomId, chatRoomType);
        return chatImageService.uploadImages(chatRoomType, roomId, files);
    }

    // 공동 구매 채팅방 정보 가져오기
    public PurchaseChatRoomResDto getRoomInfo(Long roomId){
        PurchasePost post = getPurchasePost(roomId);
        // 해당 냉장고 참여자인지 확인
        fridgeAccessValidator.validate(post.getChatRoom().getFridge().getId());
        return PurchaseChatRoomResDto.fromPurchasePost(post);
    }

    // 참여자 목록 가져오기
    public List<ParticipantsResDto> getParticipants(Long roomId){
        PurchasePost post = getPurchasePost(roomId);
        // 해당 냉장고 참여자인지 확인
        fridgeAccessValidator.validate(post.getChatRoom().getFridge().getId());
        Set<UUID> online = chatPresence.onlineMemberIds(ChatRoomType.PURCHASE, roomId);

        List<ParticipantsResDto> participantsResDtos = new ArrayList<>();
        for(ChatParticipant chatParticipant : post.getChatRoom().getParticipants()){
            Member member = chatParticipant.getMember();
            participantsResDtos.add(ParticipantsResDto.builder()
                    .memberName(member.getName())
                    .memberId(member.getId())
                    .isOnline(online.contains(member.getId()))
                    .isCreator(member.getId().equals(post.getCreator().getId()))
                    .profileImage(member.getProfileImage())
                    .build());
        }
        return participantsResDtos;
    }

    // 공동 구매 완료 버튼 누를 시 CLOSE상태로 전환
    public Long completePurchase(Long roomId){
        PurchasePost post = getPurchasePost(roomId);
        // 방장만 마감할 수 있다
        if (!post.getCreator().getId().equals(currentMember().getId())) {
            throw new AccessDeniedException("방장만 공동구매를 완료할 수 있습니다.");
        }
        // 이미 완료된 공동구매면 알림을 다시 보내지 않는다
        if (post.getJoinStatus() == JoinStatus.CLOSE) {
            return roomId;
        }
        post.updateJoinStatus(JoinStatus.CLOSE);

        // 방장을 제외한 참여자에게 종료 알림
        UUID creatorId = post.getCreator().getId();
        for (ChatParticipant participant : post.getChatRoom().getParticipants()) {
            Member receiver = participant.getMember();
            if (!receiver.getId().equals(creatorId)) {
                notificationService.create(receiver, NotificationType.ROOM_CLOSED, post);
            }
        }
        return roomId;
    }

    private Map<Long, Long> participantCounts(List<Long> roomIds) {
        return roomIds.isEmpty() ? Map.of() : RoomCount.toMap(chatParticipantRepository.countByRoomIds(roomIds));
    }

    private Member currentMember() {
        return memberRepository.findById(AuthMember.currentId())
                .orElseThrow(() -> new EntityNotFoundException("member not found"));
    }

    private ChatRoom getRoom(Long roomId, ChatRoomType type) {
        return chatRoomRepository.findByIdAndType(roomId, type)
                .orElseThrow(() -> new EntityNotFoundException("room cannot find"));
    }

    private PurchasePost getPurchasePost(Long roomId) {
        return purchasePostRepository.findByChatRoomId(roomId)
                .orElseThrow(() -> new EntityNotFoundException("room cannot find"));
    }
}
