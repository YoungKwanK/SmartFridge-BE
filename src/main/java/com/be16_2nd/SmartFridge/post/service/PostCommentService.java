package com.be16_2nd.SmartFridge.post.service;

import com.be16_2nd.SmartFridge.common.exception.BusinessException;
import com.be16_2nd.SmartFridge.common.exception.ErrorCode;
import com.be16_2nd.SmartFridge.common.service.FridgeAccessValidator;
import com.be16_2nd.SmartFridge.common.service.FridgeAccessValidator.FridgeContext;
import com.be16_2nd.SmartFridge.post.domain.Post;
import com.be16_2nd.SmartFridge.post.domain.PostComment;
import com.be16_2nd.SmartFridge.post.dto.PostCommentCreateDto;
import com.be16_2nd.SmartFridge.post.dto.PostCommentResDto;
import com.be16_2nd.SmartFridge.post.repository.PostCommentRepository;
import com.be16_2nd.SmartFridge.post.repository.PostRepository;
import com.be16_2nd.SmartFridge.member.domain.Member;
import com.be16_2nd.SmartFridge.notification.domain.NotificationType;
import com.be16_2nd.SmartFridge.notification.service.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
@RequiredArgsConstructor
public class PostCommentService {

    private final PostCommentRepository postCommentRepository;
    private final PostRepository postRepository;
    private final FridgeAccessValidator fridgeAccessValidator;
    private final NotificationService notificationService;

    public Long createPostComment(Long fridgeId, Long postId, PostCommentCreateDto createDto) {
        FridgeContext context = fridgeAccessValidator.validate(fridgeId);
        Member member = context.member();

        Post post = postRepository.findById(postId)
                .orElseThrow(ErrorCode.POST_NOT_FOUND::exception);

        if (!post.getFridge().getId().equals(fridgeId)) {
            throw new BusinessException(ErrorCode.POST_NOT_IN_FRIDGE);
        }

        PostComment postComment = createDto.fromEntity(post, member);

        postCommentRepository.save(postComment);

        post.increaseCommentCount();

        // 알림 발송 + db 저장
        notificationService.create(member, post.getMember()
                , NotificationType.NEW_COMMENT, postComment);

        return postComment.getId();
    }

    @Transactional(readOnly = true)
    public Page<PostCommentResDto> list(Long fridgeId, Long postId, Pageable pageable) {
        fridgeAccessValidator.validate(fridgeId);

        return postCommentRepository.findByPostId(postId, pageable)
                .map(PostCommentResDto::fromEntity);
    }

    public Long update(Long fridgeId, Long postId, Long commentId, String newContent) {
        FridgeContext context = fridgeAccessValidator.validate(fridgeId);
        Member member = context.member();

        PostComment postComment = postCommentRepository.findById(commentId)
                .orElseThrow(ErrorCode.COMMENT_NOT_FOUND::exception);

        if (!postComment.getPost().getId().equals(postId) || !postComment.getPost().getFridge().getId().equals(fridgeId)) {
            throw new BusinessException(ErrorCode.POST_NOT_IN_FRIDGE);
        }

        if (!postComment.getMember().getId().equals(member.getId())) {
            throw new BusinessException(ErrorCode.COMMENT_FORBIDDEN);
        }

        postComment.update(newContent);

        return postComment.getId();
    }

    public Long delete(Long fridgeId, Long postId, Long commentId) {
        FridgeContext context = fridgeAccessValidator.validate(fridgeId);
        Member member = context.member();

        PostComment postComment = postCommentRepository.findById(commentId)
                .orElseThrow(ErrorCode.COMMENT_NOT_FOUND::exception);

        if (!postComment.getPost().getId().equals(postId) || !postComment.getPost().getFridge().getId().equals(fridgeId)) {
            throw new BusinessException(ErrorCode.POST_NOT_IN_FRIDGE);
        }

        if (!postComment.getMember().getId().equals(member.getId())) {
            throw new BusinessException(ErrorCode.COMMENT_FORBIDDEN);
        }

        Post post = postComment.getPost();
        post.decreaseCommentCount();

        postCommentRepository.delete(postComment);

        return commentId;
    }
}