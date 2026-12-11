package com.be16_2nd.SmartFridge.chat.service.Validator;

import com.be16_2nd.SmartFridge.common.exception.BusinessException;
import com.be16_2nd.SmartFridge.common.exception.ErrorCode;
import java.util.UUID;

import com.be16_2nd.SmartFridge.chat.domain.ChatParticipant;
import com.be16_2nd.SmartFridge.chat.domain.ChatRoom;
import com.be16_2nd.SmartFridge.chat.domain.ChatRoomType;
import com.be16_2nd.SmartFridge.chat.repository.ChatParticipantRepository;
import com.be16_2nd.SmartFridge.chat.repository.ChatRoomRepository;
import com.be16_2nd.SmartFridge.fridge.repository.FridgeMemberRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@RequiredArgsConstructor
@Component
public class ChatRoomParticipantValidator {

    private final ChatRoomRepository chatRoomRepository;
    private final ChatParticipantRepository chatParticipantRepository;
    private final FridgeMemberRepository fridgeMemberRepository;

    // 채팅방 참여자 여부 확인 (1대1 방은 방 주인 + 냉장고 관리자가 참여자)
    // 참여자로 남아 있어도 냉장고를 떠난 회원이면 거부한다
    @Transactional(readOnly = true)
    public ChatParticipant validateParticipant(UUID memberId, Long roomId, ChatRoomType chatRoomType) {
        ChatRoom chatRoom = chatRoomRepository.findByIdAndType(roomId, chatRoomType)
                .orElseThrow(ErrorCode.CHAT_ROOM_NOT_FOUND::exception);
        ChatParticipant participant = chatParticipantRepository.findByChatRoomIdAndMemberId(roomId, memberId)
                .orElseThrow(ErrorCode.CHAT_ROOM_FORBIDDEN::exception);
        if (!fridgeMemberRepository.existsByFridgeAndMember(chatRoom.getFridge(), participant.getMember())) {
            throw new BusinessException(ErrorCode.CHAT_ROOM_FORBIDDEN);
        }
        return participant;
    }
}
