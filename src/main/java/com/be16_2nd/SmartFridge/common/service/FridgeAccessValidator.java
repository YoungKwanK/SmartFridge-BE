package com.be16_2nd.SmartFridge.common.service;

import com.be16_2nd.SmartFridge.common.exception.ErrorCode;
import com.be16_2nd.SmartFridge.common.auth.AuthMember;
import com.be16_2nd.SmartFridge.fridge.domain.Fridge;
import com.be16_2nd.SmartFridge.fridge.domain.FridgeMember;
import com.be16_2nd.SmartFridge.fridge.domain.Type;
import com.be16_2nd.SmartFridge.fridge.repository.FridgeMemberRepository;
import com.be16_2nd.SmartFridge.fridge.repository.FridgeRepository;
import com.be16_2nd.SmartFridge.member.domain.Member;
import com.be16_2nd.SmartFridge.member.domain.Role;
import com.be16_2nd.SmartFridge.member.repository.MemberRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class FridgeAccessValidator {
    private final MemberRepository memberRepository;
    private final FridgeRepository fridgeRepository;
    private final FridgeMemberRepository fridgeMemberRepository;

    public FridgeContext validate(Long fridgeId) {
        Member member = memberRepository.findById(AuthMember.currentId())
                .orElseThrow(ErrorCode.MEMBER_NOT_FOUND::exception);

        if (member.getRole() == Role.ADMIN) {
            Fridge fridge = fridgeRepository.findById(fridgeId)
                    .orElseThrow(ErrorCode.FRIDGE_NOT_FOUND::exception);
            return new FridgeContext(fridge, member, Type.MANAGER);
        }

        Fridge fridge = fridgeRepository.findById(fridgeId)
                .orElseThrow(ErrorCode.FRIDGE_NOT_FOUND::exception);

        FridgeMember fridgeMember = fridgeMemberRepository.findByFridgeAndMember(fridge, member)
                .orElseThrow(ErrorCode.FRIDGE_ACCESS_DENIED::exception);

        return new FridgeContext(fridge, member, fridgeMember.getType());
    }

    public record FridgeContext(Fridge fridge, Member member, Type type) {}
}
