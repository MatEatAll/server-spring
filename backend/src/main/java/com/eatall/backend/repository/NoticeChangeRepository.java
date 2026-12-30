package com.eatall.backend.repository;

import com.eatall.backend.domain.entity.NoticeChange;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface NoticeChangeRepository extends JpaRepository<NoticeChange, Long> {

    /** 공지 id별 변화 개수 [noticeId(Long), count(Long)]. 변화가 없는 공지는 결과에 없다(0으로 본다). */
    @Query("SELECT c.notice.id, COUNT(c) FROM NoticeChange c WHERE c.notice.id IN :noticeIds GROUP BY c.notice.id")
    List<Object[]> countByNoticeIds(@Param("noticeIds") Collection<Long> noticeIds);

    /** 이 그림 주소를 밝은·어두운 그림으로 쓰는 변화 행 수 (지운 공지의 행 포함). 0이면 파일을 지워도 된다. */
    @Query("SELECT COUNT(c) FROM NoticeChange c WHERE c.imageUrl = :url OR c.imageDarkUrl = :url")
    long countImageReferences(@Param("url") String url);
}
