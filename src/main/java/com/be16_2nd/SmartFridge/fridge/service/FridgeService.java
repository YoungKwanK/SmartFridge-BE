package com.be16_2nd.SmartFridge.fridge.service;

import com.be16_2nd.SmartFridge.common.exception.BusinessException;
import com.be16_2nd.SmartFridge.common.exception.ErrorCode;
import com.be16_2nd.SmartFridge.common.auth.AuthMember;
import com.be16_2nd.SmartFridge.post.repository.PostRepository;
import com.be16_2nd.SmartFridge.chat.domain.ChatRoom;
import com.be16_2nd.SmartFridge.chat.service.ChatImageCleanup;
import com.be16_2nd.SmartFridge.chat.service.ChatService;
import com.be16_2nd.SmartFridge.common.service.FridgeAccessValidator;
import com.be16_2nd.SmartFridge.chat.service.ManagerChatRoomLifecycle;
import com.be16_2nd.SmartFridge.food.repository.FoodRepository;
import com.be16_2nd.SmartFridge.fridge.domain.Fridge;
import com.be16_2nd.SmartFridge.fridge.domain.FridgeMember;
import com.be16_2nd.SmartFridge.fridge.domain.Type;
import com.be16_2nd.SmartFridge.fridge.dto.*;
import com.be16_2nd.SmartFridge.fridge.repository.FridgeMemberRepository;
import com.be16_2nd.SmartFridge.fridge.repository.FridgeRepository;
import com.be16_2nd.SmartFridge.member.domain.Member;
import com.be16_2nd.SmartFridge.member.repository.MemberRepository;
import com.be16_2nd.SmartFridge.notification.domain.NotificationType;
import com.be16_2nd.SmartFridge.notification.service.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@Slf4j
@RequiredArgsConstructor
public class FridgeService {

    private final FridgeRepository fridgeRepository;
    private final MemberRepository memberRepository;
    private final FridgeMemberRepository fridgeMemberRepository;
    private final ManagerChatRoomLifecycle managerChatRoomLifecycle;
    private final NotificationService notificationService;

    private final FridgeAccessValidator fridgeAccessValidator;
    private final FoodRepository foodRepository;
    private final PostRepository postRepository;
    private final ChatService chatService;
    private final ChatImageCleanup chatImageCleanup;

    @Value("${app.invite-base-url}")
    private String inviteBaseUrl;

    private String buildInviteLink(Fridge fridge) {
        return inviteBaseUrl + "/" + fridge.getInviteCode();
    }

    // 냉장고 + 관리자 멤버 + 관리자 1대1 채팅방을 한 트랜잭션으로 생성
    @Transactional
    public FridgeCreateResDto create(FridgeCreateDto fridgeCreateDto){
        Member member = memberRepository.findById(AuthMember.currentId()).orElseThrow(ErrorCode.MEMBER_NOT_FOUND::exception);
        boolean exists = fridgeRepository.existsByFridgeNameAndFridgeMemberList_Member(
                fridgeCreateDto.getFridgeName(), member);
        if (exists) {
            throw new BusinessException(ErrorCode.FRIDGE_NAME_DUPLICATED);
        }
        Fridge fridge = fridgeCreateDto.toEntity();
        fridge.getFridgeMemberList().add(FridgeMember.builder()
                        .fridge(fridge)
                        .member(member)
                        .type(Type.MANAGER)
                        .build());
        fridge.setInviteCode(UUID.randomUUID().toString());
        fridgeRepository.save(fridge);
        FridgeCreateResDto dto = FridgeCreateResDto.builder()
                .fridgeId(fridge.getId())
                .inviteLink(buildInviteLink(fridge))
                .build();
        managerChatRoomLifecycle.createManagerChatRoom(member, fridge);
        return dto;
    }

    @Transactional
    public Long update(Long fridgeId, FridgeUpdateDto fridgeUpdateDto){
        FridgeAccessValidator.FridgeContext context = fridgeAccessValidator.validate(fridgeId);
        Fridge fridge = context.fridge();
        if(!context.type().equals(Type.MANAGER)){
            throw new BusinessException(ErrorCode.FRIDGE_MANAGER_ONLY);
        }

        String newName = fridgeUpdateDto.getFridgeName();
        if (newName != null && !newName.equals(fridge.getFridgeName())) {
            Optional<Fridge> existing = fridgeRepository.findByFridgeName(newName);
            if (existing.isPresent() && !existing.get().getId().equals(fridgeId)) {
                throw new BusinessException(ErrorCode.FRIDGE_NAME_DUPLICATED);
            }
        }
        fridge.updateFridge(fridgeUpdateDto);
        return fridge.getId();
    }

    @Transactional(readOnly = true)
    public List<FridgeMemberWithRoomIdResDto> findByFridgeMember(Long fridgeId){
        FridgeAccessValidator.FridgeContext context = fridgeAccessValidator.validate(fridgeId);
        Fridge fridge = context.fridge();
        Member manager = context.member();

        if (context.type() != Type.MANAGER) {
            throw new BusinessException(ErrorCode.FRIDGE_MANAGER_ONLY);
        }
        // 멤버 수와 상관없이 쿼리 3번: 멤버(회원 포함), 1대1 방, 관리자가 안 읽은 수
        List<FridgeMember> fridgeMembers = fridgeMemberRepository.findByFridgeWithMember(fridge);
        Map<UUID, Long> roomIdByOwner = managerChatRoomLifecycle.managerRoomIdsByOwner(fridge);
        Map<Long, Long> unreadByRoom = managerChatRoomLifecycle.countUnread(roomIdByOwner.values(), manager);

        List<FridgeMemberWithRoomIdResDto> fridgeMemberWithRoomIdResDtos = new ArrayList<>();
        for(FridgeMember fridgeMember : fridgeMembers){
            Long roomId = roomIdByOwner.get(fridgeMember.getMember().getId());
            if (roomId == null) {
                throw new BusinessException(ErrorCode.CHAT_ROOM_NOT_FOUND);
            }
            // 해당 사용자의 채팅메시지 중에 관리자가 안읽은 메시지
            Long unReadCount = unreadByRoom.getOrDefault(roomId, 0L);
            fridgeMemberWithRoomIdResDtos.add(FridgeMemberWithRoomIdResDto.fromEntity(fridgeMember, roomId, unReadCount));
        }
        return fridgeMemberWithRoomIdResDtos;
    }

    @Transactional(readOnly = true)
    public FridgeListDto fridgeDetail(Long fridgeId) {
        FridgeAccessValidator.FridgeContext context =  fridgeAccessValidator.validate(fridgeId);
        return FridgeListDto.fromEntity(context.fridge(),context.type());
    }

    @Transactional(readOnly = true)
    public List<FridgeListDto> findMyFridges() {
        Member member = memberRepository.findById(AuthMember.currentId())
                .orElseThrow(ErrorCode.MEMBER_NOT_FOUND::exception);

        List<FridgeMember> fridgeMembers = fridgeMemberRepository.findAllByMember(member);

        return fridgeMembers.stream()
                .map(fridgeMember -> FridgeListDto.from(fridgeMember,
                        fridgeMember.getType() == Type.MANAGER ? buildInviteLink(fridgeMember.getFridge()) : null))
                .collect(Collectors.toList());
    }

    // 냉장고 멤버 추가 + 1대1 채팅방 생성 + 관리자 알림 저장을 한 트랜잭션으로 (중간에 실패하면 모두 취소)
    @Transactional
    public Long joinFridge(String inviteCode){
        Member member = memberRepository.findById(AuthMember.currentId())
                .orElseThrow(ErrorCode.MEMBER_NOT_FOUND::exception);

        Fridge fridge = fridgeRepository.findByInviteCode(inviteCode)
                .orElseThrow(ErrorCode.INVALID_INVITE_CODE::exception);

        if (fridgeMemberRepository.existsByFridgeAndMember(fridge, member)) {
            return fridge.getId();
        }

        fridgeMemberRepository.save(FridgeMember.builder()
                .fridge(fridge)
                .member(member)
                .build());

        managerChatRoomLifecycle.createManagerChatRoom(member, fridge);

        Member receiver = fridgeMemberRepository.findByFridgeAndType(fridge, Type.MANAGER)
                .orElseThrow(ErrorCode.FRIDGE_MEMBER_NOT_FOUND::exception).getMember();

        // 알림 발송 + db 저장
        notificationService.create(member, receiver, NotificationType.NEW_MEMBER, fridge);

        return fridge.getId();
    }

    @Transactional
    public Long deleteFridge(Long fridgeId) {
        FridgeAccessValidator.FridgeContext context = fridgeAccessValidator.validate(fridgeId);
        if(!context.type().equals(Type.MANAGER)){
            throw new BusinessException(ErrorCode.FRIDGE_MANAGER_ONLY);
        } else {
            // 냉장고와 함께 지워지는 채팅방들의 메시지 이미지도 커밋 뒤 S3에서 삭제
            chatImageCleanup.beforeFridgeDeleted(context.fridge().getId());
            fridgeRepository.deleteById(context.fridge().getId());
        }
        return context.fridge().getId();
    }

    @Transactional
    public Long leaveFridge(Long fridgeId){
        FridgeAccessValidator.FridgeContext context = fridgeAccessValidator.validate(fridgeId);
        if(!context.type().equals(Type.COMMON)){
            throw new BusinessException(ErrorCode.FRIDGE_MANAGER_CANNOT_LEAVE);
        } else {
            fridgeMemberRepository.deleteByFridgeAndMember(context.fridge(), context.member());
            // 식품은 삭제하지 않고 등록자 없음 + 공유 식품으로 남김
            foodRepository.releaseAllByFridgeAndMember(context.fridge(), context.member());
            managerChatRoomLifecycle.deleteManagerChatRoom(context.member(), context.fridge());
            // 공동구매 방부터 정리한다: 만든 방은 게시판 공동구매 글과 같이 지워지므로, 게시글 일괄 삭제가 먼저 오면
            // purchase_post 가 지운 게시글을 가리킨 채로 flush 되어 오류가 난다
            chatService.leaveAllPurchaseChatRooms(context.fridge(), context.member());
            postRepository.deleteAllByFridgeAndMember(context.fridge(), context.member());
        }
        return context.fridge().getId();
    }

    @Transactional
    public void delegateManager(Long fridgeId, UUID memberId) {
        FridgeAccessValidator.FridgeContext context = fridgeAccessValidator.validate(fridgeId);
        if (context.type() != Type.MANAGER) {
            throw new BusinessException(ErrorCode.FRIDGE_MANAGER_ONLY);
        }
        Fridge fridge = context.fridge();
        Member currentManager = context.member();

        Member newManager = memberRepository.findById(memberId)
                .orElseThrow(ErrorCode.MEMBER_NOT_FOUND::exception);

        FridgeMember currentFridgeManager = fridgeMemberRepository.findByFridgeAndMember(fridge, currentManager)
                .orElseThrow(ErrorCode.FRIDGE_MEMBER_NOT_FOUND::exception);
        currentFridgeManager.setType(Type.COMMON);

        FridgeMember newFridgeManager = fridgeMemberRepository.findByFridgeAndMember(fridge, newManager)
                .orElseThrow(() -> new BusinessException(ErrorCode.FRIDGE_ACCESS_DENIED, "새로 지정할 관리자가 이 냉장고의 멤버가 아니에요."));
        newFridgeManager.setType(Type.MANAGER);

        // 1대1 채팅방의 관리자 참여자를 새 관리자로 교체 (읽음 커서 이어받음)
        managerChatRoomLifecycle.delegateManager(fridge, newManager);
    }

    @Transactional
    public void removeMember(Long fridgeId, UUID memberId) {
        FridgeAccessValidator.FridgeContext context = fridgeAccessValidator.validate(fridgeId);

        if (context.type() != Type.MANAGER) {
            throw new BusinessException(ErrorCode.FRIDGE_MANAGER_ONLY);
        }

        if (context.member().getId().equals(memberId)) {
            throw new BusinessException(ErrorCode.FRIDGE_MANAGER_CANNOT_REMOVE_SELF);
        }

        Fridge fridge = context.fridge();

        Member memberToDelete = memberRepository.findById(memberId)
                .orElseThrow(ErrorCode.MEMBER_NOT_FOUND::exception);

        FridgeMember fridgeMemberToDelete = fridgeMemberRepository.findByFridgeAndMember(fridge, memberToDelete)
                .orElseThrow(ErrorCode.FRIDGE_MEMBER_NOT_FOUND::exception);

        fridgeMemberRepository.delete(fridgeMemberToDelete);
        // 나가기와 같은 규칙: 강퇴된 멤버의 식품은 등록자 없음 + 공유 식품으로 남김
        foodRepository.releaseAllByFridgeAndMember(fridge, memberToDelete);
        managerChatRoomLifecycle.deleteManagerChatRoom(memberToDelete, fridge);
        chatService.leaveForcePurchaseChatRoom(fridgeId, memberId);
    }

    @Transactional
    public String getFridgeMemberType(Long fridgeId) {
        FridgeAccessValidator.FridgeContext context = fridgeAccessValidator.validate(fridgeId);
        Member member = context.member();
        Fridge fridge = context.fridge();
        return fridgeMemberRepository.findByFridgeAndMember(fridge, member).orElseThrow(ErrorCode.FRIDGE_MEMBER_NOT_FOUND::exception).getType().toString();
    }
}
