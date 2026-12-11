package com.be16_2nd.SmartFridge.post.service;

import com.be16_2nd.SmartFridge.common.exception.BusinessException;
import com.be16_2nd.SmartFridge.common.exception.ErrorCode;
import com.be16_2nd.SmartFridge.common.auth.AuthMember;
import com.be16_2nd.SmartFridge.chat.domain.PurchasePost;
import com.be16_2nd.SmartFridge.chat.repository.PurchasePostRepository;
import com.be16_2nd.SmartFridge.chat.service.ChatService;
import com.be16_2nd.SmartFridge.common.service.FridgeAccessValidator;
import com.be16_2nd.SmartFridge.common.service.FridgeAccessValidator.FridgeContext;
import com.be16_2nd.SmartFridge.post.domain.Post;
import com.be16_2nd.SmartFridge.post.domain.PostCategory;
import com.be16_2nd.SmartFridge.post.domain.PostImage;
import com.be16_2nd.SmartFridge.post.dto.*;
import com.be16_2nd.SmartFridge.post.repository.PostImageRepository;
import com.be16_2nd.SmartFridge.post.repository.PostRepository;
import com.be16_2nd.SmartFridge.common.service.PostStatsService;
import com.be16_2nd.SmartFridge.common.service.RabbitMqService;
import com.be16_2nd.SmartFridge.fridge.domain.Fridge;
import com.be16_2nd.SmartFridge.fridge.domain.FridgeMember;
import com.be16_2nd.SmartFridge.fridge.domain.Type;
import com.be16_2nd.SmartFridge.fridge.repository.FridgeMemberRepository;
import com.be16_2nd.SmartFridge.member.domain.Member;
import com.be16_2nd.SmartFridge.member.repository.MemberRepository;
import com.be16_2nd.SmartFridge.notification.domain.NotificationType;
import com.be16_2nd.SmartFridge.notification.service.NotificationService;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@Transactional
@RequiredArgsConstructor
public class PostService {

    private final FridgeAccessValidator fridgeAccessValidator;
    private final PostRepository postRepository;
    private final MemberRepository memberRepository;
    private final PostImageRepository postImageRepository;
    private final PostImageService postImageService;
    private final NotificationService notificationService;
    private final FridgeMemberRepository fridgeMemberRepository;
    private final PostStatsService postStatsService;
    private final RabbitMqService rabbitMqService;
    private final ChatService chatService;
    private final PurchasePostRepository purchasePostRepository;

    public Long createPost(Long fridgeId, PostCreateDto createDto) {
        FridgeContext context = fridgeAccessValidator.validate(fridgeId);
        Member member = context.member();
        Fridge fridge = context.fridge();

        PostCategory postCategory = createDto.getCategory();
        validateCategory(postCategory, context.type());
        if (postCategory == PostCategory.공동구매) {
            validatePurchase(createDto);
        }

        Post post = Post.builder()
                .title(createDto.getTitle())
                .content(createDto.getContent())
                .member(member)
                .fridge(fridge)
                .category(postCategory)
                .build();
        postRepository.save(post);

        List<String> imageUrls = createDto.getImageUrls();
        if (imageUrls != null && !imageUrls.isEmpty()) {
            imageUrls.forEach(url -> {
                PostImage postImage = PostImage.builder().imageUrl(url).post(post).build();
                postImageRepository.save(postImage);
            });
        }

        // 공동구매 글은 채팅방을 같이 연다
        if (postCategory == PostCategory.공동구매) {
            chatService.openPurchaseRoom(member, fridge, post, createDto.getMaxParticipants(), createDto.getProductUrl());
        }

        if (postCategory == PostCategory.공지사항) {
            List<FridgeMember> fridgeMemberList = fridgeMemberRepository
                    .findAllByFridgeAndType(fridge, Type.COMMON);

            for (FridgeMember fridgeMember : fridgeMemberList) {
                notificationService.create(member, fridgeMember.getMember(),
                        NotificationType.NEW_ANNOUNCEMENT, post);
            }
        }
        return post.getId();
    }

    public Long updatePost(Long fridgeId, Long postId, PostUpdateDto updateDto) {
        FridgeContext context = fridgeAccessValidator.validate(fridgeId);
        // 수정으로 공지사항을 만드는 것도 작성과 같이 관리자만 가능
        validateCategory(updateDto.getCategory(), context.type());

        Post post = postRepository.findById(postId).orElseThrow(ErrorCode.POST_NOT_FOUND::exception);

        if (!post.getFridge().getId().equals(fridgeId)) {
            throw new BusinessException(ErrorCode.POST_NOT_IN_FRIDGE);
        }

        Member member = memberRepository.findById(AuthMember.currentId()).orElseThrow(ErrorCode.MEMBER_NOT_FOUND::exception);

        if (!post.getMember().getId().equals(member.getId())) {
            throw new BusinessException(ErrorCode.POST_FORBIDDEN);
        }

        // 공동구매 글은 채팅방과 연결되어 있어서 다른 카테고리와 서로 바꿀 수 없다
        if ((post.getCategory() == PostCategory.공동구매) != (updateDto.getCategory() == PostCategory.공동구매)) {
            throw new BusinessException(ErrorCode.PURCHASE_CATEGORY_LOCKED);
        }

        List<String> newImageUrls = updateDto.getImageUrls() != null ?
                updateDto.getImageUrls() : new ArrayList<>();

        List<String> oldImageUrls = post.getImages().stream()
                .map(PostImage::getImageUrl)
                .collect(Collectors.toList());

        oldImageUrls.stream()
                .filter(url -> !newImageUrls.contains(url))
                .forEach(postImageService::deleteImage);

        post.getImages().clear();
        newImageUrls.stream()
                .map(url -> PostImage.builder().imageUrl(url).post(post).build())
                .forEach(postImage -> post.getImages().add(postImage));

        post.updatePost(updateDto);
        // 채팅방 이름도 게시글 제목에 맞춘다
        if (post.getCategory() == PostCategory.공동구매) {
            purchasePostRepository.findByPostId(post.getId())
                    .ifPresent(purchasePost -> purchasePost.updateTitle(post.getTitle()));
        }

        return post.getId();
    }

    public void deletePost(Long fridgeId, Long postId) {
        fridgeAccessValidator.validate(fridgeId);

        Post post = postRepository.findById(postId).orElseThrow(ErrorCode.POST_NOT_FOUND::exception);

        if (!post.getFridge().getId().equals(fridgeId)) {
            throw new BusinessException(ErrorCode.POST_NOT_IN_FRIDGE);
        }

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        Member member = memberRepository.findById(AuthMember.parse(authentication.getName())).orElseThrow(ErrorCode.MEMBER_NOT_FOUND::exception);

        if (!post.getMember().getId().equals(member.getId())) {
            throw new BusinessException(ErrorCode.POST_FORBIDDEN);
        }

        // 공동구매 글이면 채팅방은 남기고 연결만 끊는다
        purchasePostRepository.findByPostId(post.getId()).ifPresent(PurchasePost::detachPost);

        post.getImages().forEach(image -> postImageService.deleteImage(image.getImageUrl()));
        postRepository.delete(post);
    }

    @Transactional
    public PostDetailDto findById(Long fridgeId, Long postId) {
        FridgeContext context = fridgeAccessValidator.validate(fridgeId);
        Member member = context.member();
        Post post = postRepository.findById(postId)
                .orElseThrow(ErrorCode.POST_NOT_FOUND::exception);

        if(!post.getFridge().getId().equals(fridgeId)){
            throw new BusinessException(ErrorCode.POST_NOT_IN_FRIDGE);
        }

        postStatsService.incrementViewCount(post.getId());

        Long viewCount = postStatsService.getViewCount(post.getId());
        Long likeCount = postStatsService.getLikeCount(post.getId());

        Boolean likedByUser = postStatsService.isLiked(post.getId(),member.getId());

        rabbitMqService.publishViewUpdate(post.getId());

        PostDetailDto postDetailDto = PostDetailDto.fromEntity(post,viewCount,likeCount, likedByUser);
        if (post.getCategory() == PostCategory.공동구매) {
            purchasePostRepository.findByPostId(post.getId())
                    .ifPresent(purchasePost -> postDetailDto.setPurchase(PostPurchaseDto.fromEntity(purchasePost, member)));
        }
        return postDetailDto;
    }

    @Transactional(readOnly = true)
    public Page<PostResDto> findByPosts(Long fridgeId, Pageable pageable, PostSearchDto postSearchDto, String categoryName) {
        Member member = fridgeAccessValidator.validate(fridgeId).member();

        Specification<Post> fridgeSpec = (root, query, cb) -> cb.equal(root.get("fridge").get("id"), fridgeId);

        Specification<Post> searchSpec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (categoryName != null && !categoryName.equals("전체")) {
                predicates.add(cb.equal(root.get("category"), toCategory(categoryName)));
            }
            if (postSearchDto.getKeyword() != null && !postSearchDto.getKeyword().isBlank()) {
                String keywordPattern = "%" + postSearchDto.getKeyword() + "%";
                Predicate titleLike = cb.like(root.get("title"), keywordPattern);
                Predicate writerLike = cb.like(root.get("member").get("name"), keywordPattern);
                predicates.add(cb.or(titleLike, writerLike));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Specification<Post> finalSpec = fridgeSpec.and(searchSpec);
        Pageable sortedPageable = PageRequest.of(
                pageable.getPageNumber(),
                pageable.getPageSize(),
                // 고정 글을 맨 위에 (최근에 고정한 글이 먼저), 그 아래는 최신 글 순
                Sort.by(Sort.Order.desc("pinned"), Sort.Order.desc("pinnedAt"), Sort.Order.desc("createdTime"))
        );
        Page<Post> postList = postRepository.findAll(finalSpec, sortedPageable);
        Map<Long, PurchasePost> purchaseByPostId = findPurchasesOf(postList.getContent());
        Map<Long, String> thumbnailByPostId = findThumbnailsOf(postList.getContent());
        Map<Long, Long> viewCountByPostId = postStatsService.getViewCounts(postList.map(Post::getId).getContent());
        return postList.map(post -> {
            PostResDto postResDto = PostResDto.fromEntity(post, viewCountByPostId.getOrDefault(post.getId(), 0L));
            postResDto.setThumbnailUrl(thumbnailByPostId.get(post.getId()));
            PurchasePost purchasePost = purchaseByPostId.get(post.getId());
            if (purchasePost != null) {
                postResDto.setPurchase(PostPurchaseDto.fromEntity(purchasePost, member));
            }
            return postResDto;
        });
    }

    // 목록에 있는 글의 대표 이미지(첫 번째 첨부 이미지)를 한 번에 찾는다 (글마다 이미지 목록을 불러오지 않게)
    private Map<Long, String> findThumbnailsOf(List<Post> posts) {
        if (posts.isEmpty()) {
            return Map.of();
        }
        List<Long> postIds = posts.stream().map(Post::getId).toList();
        return postImageRepository.findThumbnailsByPostIds(postIds).stream()
                .collect(Collectors.toMap(PostImageRepository.PostThumbnail::getPostId,
                        PostImageRepository.PostThumbnail::getImageUrl));
    }

    // 목록에 있는 공동구매 글의 모집 정보를 한 번에 찾는다 (글마다 따로 조회하지 않게)
    private Map<Long, PurchasePost> findPurchasesOf(List<Post> posts) {
        List<Long> purchasePostIds = posts.stream()
                .filter(post -> post.getCategory() == PostCategory.공동구매)
                .map(Post::getId)
                .toList();
        if (purchasePostIds.isEmpty()) {
            return Map.of();
        }
        return purchasePostRepository.findByPostIdIn(purchasePostIds).stream()
                .collect(Collectors.toMap(purchasePost -> purchasePost.getPost().getId(), Function.identity()));
    }

    public void addLike(Long fridgeId, Long postId) {
        FridgeContext context = fridgeAccessValidator.validate(fridgeId);
        Member member = context.member();
        Post post = postRepository.findById(postId)
                .orElseThrow(ErrorCode.POST_NOT_FOUND::exception);

        if (!post.getFridge().getId().equals(fridgeId)) {
            throw new BusinessException(ErrorCode.POST_NOT_IN_FRIDGE);
        }
        postStatsService.addLike(post.getId(), member.getId());
        rabbitMqService.publishLikeUpdate(post.getId(),member.getId());
    }

    public void removeLike(Long fridgeId,Long postId) {
        FridgeContext context = fridgeAccessValidator.validate(fridgeId);
        Member member = context.member();
        Post post = postRepository.findById(postId)
                .orElseThrow(ErrorCode.POST_NOT_FOUND::exception);

        if (!post.getFridge().getId().equals(fridgeId)) {
            throw new BusinessException(ErrorCode.POST_NOT_IN_FRIDGE);
        }
        postStatsService.removeLike(post.getId(), member.getId());
        rabbitMqService.publishUnLikeUpdate(post.getId(),member.getId());
    }

    public List<String> findAllCategories() {
        return Arrays.stream(PostCategory.values())
                .map(PostCategory::name)
                .toList();
    }

    // 상단 고정 / 해제 전환. 공지사항만 고정 가능, 냉장고 관리자만
    public boolean togglePin(Long fridgeId, Long postId) {
        FridgeContext context = fridgeAccessValidator.validate(fridgeId);
        if (context.type() != Type.MANAGER) {
            throw new BusinessException(ErrorCode.NOTICE_MANAGER_ONLY);
        }

        Post post = postRepository.findById(postId)
                .orElseThrow(ErrorCode.POST_NOT_FOUND::exception);
        if (!post.getFridge().getId().equals(fridgeId)) {
            throw new BusinessException(ErrorCode.POST_NOT_IN_FRIDGE);
        }

        if (!post.isPinned() && post.getCategory() != PostCategory.공지사항) {
            throw new BusinessException(ErrorCode.NOTICE_ONLY_PINNABLE);
        }

        post.togglePin();
        return post.isPinned();
    }

    // 카테고리 필수, 공지사항은 냉장고 관리자만
    private void validateCategory(PostCategory category, Type memberType) {
        if (category == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "카테고리를 선택해주세요.");
        }
        if (category == PostCategory.공지사항 && memberType != Type.MANAGER) {
            throw new BusinessException(ErrorCode.NOTICE_MANAGER_ONLY);
        }
    }

    // 공동구매 글의 모집 인원·상품 링크 확인 (채팅방 생성 요청과 같은 기준)
    private void validatePurchase(PostCreateDto createDto) {
        Integer maxParticipants = createDto.getMaxParticipants();
        if (maxParticipants == null
                || maxParticipants < PurchasePost.MIN_PARTICIPANTS
                || maxParticipants > PurchasePost.MAX_PARTICIPANTS) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "모집 인원은 " + PurchasePost.MIN_PARTICIPANTS + "~"
                    + PurchasePost.MAX_PARTICIPANTS + "명이어야 합니다.");
        }
        String productUrl = createDto.getProductUrl();
        if (productUrl != null && (productUrl.length() > 255 || !productUrl.matches(PurchasePost.PRODUCT_URL_PATTERN))) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "상품 링크는 http(s) 주소여야 합니다.");
        }
    }

    // 목록 필터의 카테고리 이름을 enum으로 변환
    private PostCategory toCategory(String categoryName) {
        try {
            return PostCategory.valueOf(categoryName);
        } catch (IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.CATEGORY_NOT_FOUND, "없는 카테고리예요: " + categoryName);
        }
    }

}