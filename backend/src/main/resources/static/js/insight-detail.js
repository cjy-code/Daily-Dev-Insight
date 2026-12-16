(function () {
    const MAX_COMMENT_DEPTH = 4;
    const DELETED_COMMENT_CONTENT = '삭제된 댓글입니다.';
    const DELETED_COMMENT_AUTHOR_NAME = '삭제된 사용자';

    /**
     * 데모(읽기 전용) 계정 여부. 상세 루트의 data-read-only 값으로 정하며, 참이면 댓글·답글·삭제 버튼을 만들지 않고
     * 좋아요·북마크·댓글 요청 처리기를 등록하지 않는다. 실제 차단은 서버 권한 검사가 담당한다.
     * (docs/02-design/features/demo-account.md §2.6)
     */
    let readOnly = false;

    /**
     * @date 2026-04-15
     * @desc JSON 요청 공통 처리와 에러 메시지 변환을 수행합니다.
     */
    async function requestJson(url, options) {
        const response = await fetch(url, options);
        if (!response.ok) {
            let message = '요청 처리 중 오류가 발생했습니다.';
            try {
                const errorBody = await response.json();
                if (errorBody && errorBody.message) {
                    message = errorBody.message;
                }
            } catch (ignored) {
                message = '요청 처리 중 오류가 발생했습니다.';
            }
            throw new Error(message);
        }
        return response.json();
    }

    /**
     * @date 2026-04-15
     * @desc 댓글/대댓글을 포함한 총 댓글 수를 재귀 계산합니다.
     */
    function countTotalComments(comments) {
        if (!Array.isArray(comments) || comments.length === 0) {
            return 0;
        }

        return comments.reduce(function (total, comment) {
            return total + 1 + countTotalComments(comment.replies || []);
        }, 0);
    }

    /**
     * @date 2026-04-15
     * @desc 상세 페이지 DOM에 집계 데이터와 버튼 상태를 반영합니다.
     */
    function renderEngagement(root, detailState) {
        const viewCountNode = root.querySelector('[data-view-count]');
        const likeCountNode = root.querySelector('[data-like-count]');
        const bookmarkCountNode = root.querySelector('[data-bookmark-count]');
        const commentCountNode = root.querySelector('[data-comment-count]');
        const likeButton = root.querySelector('[data-like-button]');
        const bookmarkButton = root.querySelector('[data-bookmark-button]');

        if (viewCountNode) {
            viewCountNode.textContent = String(detailState.viewCount || 0);
        }
        if (likeCountNode) {
            likeCountNode.textContent = String(detailState.likeCount || 0);
        }
        if (bookmarkCountNode) {
            bookmarkCountNode.textContent = String(detailState.bookmarkCount || 0);
        }
        if (commentCountNode) {
            commentCountNode.textContent = String(countTotalComments(detailState.comments || []));
        }
        if (likeButton) {
            likeButton.classList.toggle('active', !!detailState.liked);
        }
        if (bookmarkButton) {
            bookmarkButton.classList.toggle('active', !!detailState.bookmarked);
        }
    }

    /**
     * @date 2026-04-15
     * @desc 대댓글 입력 폼 HTML을 생성합니다.
     */
    function buildReplyFormHtml(parentCommentId) {
        return [
            '<form class="reply-form" data-reply-form data-parent-comment-id="' + parentCommentId + '">',
            '<textarea data-reply-input maxlength="500" placeholder="답글을 입력하세요. (최대 500자)"></textarea>',
            '<div class="reply-form-actions">',
            '<button type="submit" class="reply-submit-button">답글 등록</button>',
            '<button type="button" class="reply-cancel-button" data-reply-cancel>취소</button>',
            '</div>',
            '</form>'
        ].join('');
    }

    /**
     * @date 2026-08-07
     * @desc 삭제 상태와 최대 시각 깊이를 반영하여 댓글 1건을 계층형 HTML 문자열로 렌더링합니다.
     */
    function buildCommentHtml(comment, depth) {
        const cappedDepth = Math.min(Math.max(depth, 0), MAX_COMMENT_DEPTH);
        const deleted = comment.deleted === true;
        const createdAt = comment.createdAt ? String(comment.createdAt).replace('T', ' ').slice(0, 16) : '';
        const authorName = deleted ? DELETED_COMMENT_AUTHOR_NAME : (comment.authorName || '');
        const content = deleted ? DELETED_COMMENT_CONTENT : (comment.content || '');
        const deleteButton = !readOnly && !deleted && comment.mine
            ? '<button type="button" class="delete-button" data-comment-delete>삭제</button>'
            : '';
        const replyButton = readOnly
            ? ''
            : '<button type="button" class="reply-button" data-comment-reply>답글</button>';
        const replies = Array.isArray(comment.replies) ? comment.replies : [];
        const replyListHtml = replies.length > 0
            ? '<ul class="comment-reply-list">' + replies.map(function (reply) {
                return buildCommentHtml(reply, depth + 1);
            }).join('') + '</ul>'
            : '';

        return [
            '<li class="comment-item' + (depth > 0 ? ' comment-item-reply' : '')
                + ' depth-' + cappedDepth + (deleted ? ' comment-item-deleted' : '')
                + '" data-comment-id="' + comment.id + '">',
            '<div class="comment-meta">',
            '<strong>' + escapeHtml(authorName) + '</strong>',
            '<span>' + escapeHtml(createdAt) + '</span>',
            '</div>',
            '<p>' + escapeHtml(content) + '</p>',
            '<div class="comment-actions">',
            replyButton,
            deleteButton,
            '</div>',
            '<div class="reply-form-slot" data-reply-slot></div>',
            replyListHtml,
            '</li>'
        ].join('');
    }

    /**
     * @date 2026-04-15
     * @desc 댓글 목록을 최신 상태로 렌더링합니다.
     */
    function renderComments(root, comments) {
        const listNode = root.querySelector('[data-comment-list]');
        if (!listNode) {
            return;
        }

        if (!Array.isArray(comments) || comments.length === 0) {
            listNode.innerHTML = '<li class="comment-empty">등록된 댓글이 없습니다.</li>';
            return;
        }

        listNode.innerHTML = comments.map(function (comment) {
            return buildCommentHtml(comment, 0);
        }).join('');
    }

    /**
     * @date 2026-04-15
     * @desc HTML 문자열을 이스케이프합니다.
     */
    function escapeHtml(value) {
        return String(value)
            .replace(/&/g, '&amp;')
            .replace(/</g, '&lt;')
            .replace(/>/g, '&gt;')
            .replace(/"/g, '&quot;')
            .replace(/'/g, '&#39;');
    }

    /**
     * @date 2026-04-15
     * @desc CSRF 헤더 정보를 DOM 메타 태그에서 조회합니다.
     */
    function buildCsrfHeaders() {
        const tokenNode = document.querySelector('meta[name="_csrf"]');
        const headerNode = document.querySelector('meta[name="_csrf_header"]');
        if (!tokenNode || !headerNode) {
            return {};
        }
        return {
            [headerNode.content]: tokenNode.content
        };
    }

    /**
     * @date 2026-04-15
     * @desc 선택한 댓글 아래 대댓글 입력 폼을 토글합니다.
     */
    function toggleReplyForm(commentItem, parentCommentId) {
        const slot = commentItem.querySelector('[data-reply-slot]');
        if (!slot) {
            return;
        }

        const existingForm = slot.querySelector('[data-reply-form]');
        if (existingForm) {
            slot.innerHTML = '';
            return;
        }

        slot.innerHTML = buildReplyFormHtml(parentCommentId);
        const replyInput = slot.querySelector('[data-reply-input]');
        if (replyInput instanceof HTMLElement) {
            replyInput.focus();
        }
    }

    /**
     * @date 2026-04-15
     * @desc 상세 페이지 상호작용 이벤트를 초기화합니다.
     */
    function initDetailPage() {
        const root = document.querySelector('.detail-page');
        if (!root) {
            return;
        }

        readOnly = root.dataset.readOnly === 'true';
        const apiPath = root.dataset.apiPath;
        const likeButton = root.querySelector('[data-like-button]');
        const bookmarkButton = root.querySelector('[data-bookmark-button]');
        const commentForm = root.querySelector('[data-comment-form]');
        const commentInput = root.querySelector('[data-comment-input]');
        const csrfHeaders = buildCsrfHeaders();

        if (!apiPath) {
            return;
        }

        const renderFromState = function (state) {
            renderEngagement(root, state);
            renderComments(root, state.comments || []);
        };

        if (likeButton && !readOnly) {
            likeButton.addEventListener('click', async function () {
                try {
                    const result = await requestJson(apiPath + '/likes/toggle', {
                        method: 'POST',
                        headers: Object.assign({ 'Content-Type': 'application/json' }, csrfHeaders)
                    });
                    likeButton.classList.toggle('active', !!result.active);
                    const likeCountNode = root.querySelector('[data-like-count]');
                    if (likeCountNode) {
                        likeCountNode.textContent = String(result.count || 0);
                    }
                } catch (error) {
                    window.alert(error.message);
                }
            });
        }

        if (bookmarkButton && !readOnly) {
            bookmarkButton.addEventListener('click', async function () {
                try {
                    const result = await requestJson(apiPath + '/bookmarks/toggle', {
                        method: 'POST',
                        headers: Object.assign({ 'Content-Type': 'application/json' }, csrfHeaders)
                    });
                    bookmarkButton.classList.toggle('active', !!result.active);
                    const bookmarkCountNode = root.querySelector('[data-bookmark-count]');
                    if (bookmarkCountNode) {
                        bookmarkCountNode.textContent = String(result.count || 0);
                    }
                } catch (error) {
                    window.alert(error.message);
                }
            });
        }

        if (commentForm && commentInput && !readOnly) {
            commentForm.addEventListener('submit', async function (event) {
                event.preventDefault();
                const content = commentInput.value.trim();
                if (!content) {
                    window.alert('댓글 내용을 입력해 주세요.');
                    return;
                }

                try {
                    const state = await requestJson(apiPath + '/comments', {
                        method: 'POST',
                        headers: Object.assign({ 'Content-Type': 'application/json' }, csrfHeaders),
                        body: JSON.stringify({ content: content, parentCommentId: null })
                    });
                    renderFromState(state);
                    commentInput.value = '';
                } catch (error) {
                    window.alert(error.message);
                }
            });
        }

        const commentList = root.querySelector('[data-comment-list]');
        if (commentList && !readOnly) {
            commentList.addEventListener('click', async function (event) {
                const target = event.target;
                if (!(target instanceof HTMLElement)) {
                    return;
                }

                if (target.matches('[data-comment-reply]')) {
                    const commentItem = target.closest('[data-comment-id]');
                    if (!commentItem) {
                        return;
                    }

                    const parentCommentId = commentItem.getAttribute('data-comment-id');
                    if (!parentCommentId) {
                        return;
                    }

                    toggleReplyForm(commentItem, parentCommentId);
                    return;
                }

                if (target.matches('[data-reply-cancel]')) {
                    const replyForm = target.closest('[data-reply-form]');
                    if (!replyForm) {
                        return;
                    }
                    const slot = replyForm.closest('[data-reply-slot]');
                    if (slot) {
                        slot.innerHTML = '';
                    }
                    return;
                }

                if (!target.matches('[data-comment-delete]')) {
                    return;
                }

                const item = target.closest('[data-comment-id]');
                if (!item) {
                    return;
                }
                const commentId = item.getAttribute('data-comment-id');
                if (!commentId) {
                    return;
                }
                if (!window.confirm('댓글을 삭제하시겠습니까?')) {
                    return;
                }

                try {
                    const state = await requestJson(apiPath + '/comments/' + encodeURIComponent(commentId), {
                        method: 'DELETE',
                        headers: Object.assign({ 'Content-Type': 'application/json' }, csrfHeaders)
                    });
                    renderFromState(state);
                    window.alert('댓글이 삭제되었습니다.');
                } catch (error) {
                    window.alert(error.message);
                }
            });

            commentList.addEventListener('submit', async function (event) {
                const target = event.target;
                if (!(target instanceof HTMLFormElement) || !target.matches('[data-reply-form]')) {
                    return;
                }
                event.preventDefault();

                const parentCommentId = target.getAttribute('data-parent-comment-id');
                const replyInput = target.querySelector('[data-reply-input]');
                if (!(replyInput instanceof HTMLTextAreaElement) || !parentCommentId) {
                    return;
                }

                const content = replyInput.value.trim();
                if (!content) {
                    window.alert('답글 내용을 입력해 주세요.');
                    return;
                }

                try {
                    const state = await requestJson(apiPath + '/comments', {
                        method: 'POST',
                        headers: Object.assign({ 'Content-Type': 'application/json' }, csrfHeaders),
                        body: JSON.stringify({
                            content: content,
                            parentCommentId: Number(parentCommentId)
                        })
                    });
                    renderFromState(state);
                } catch (error) {
                    window.alert(error.message);
                }
            });
        }

        requestJson(apiPath, {
            method: 'GET',
            headers: Object.assign({ 'Content-Type': 'application/json' }, csrfHeaders)
        }).then(renderFromState).catch(function () {
            renderComments(root, []);
        });
    }

    initDetailPage();
})();
