package com.eatall.backend.domain.entity;

import com.eatall.backend.domain.common.BaseEntity;
import com.eatall.backend.domain.enums.MapAuthority;
import com.eatall.backend.domain.enums.GroupCategory;
import com.eatall.backend.domain.enums.PlaceCategory;
import com.eatall.backend.domain.mapping.MapInvitation;
import com.eatall.backend.domain.mapping.MapParticipation;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.ColumnDefault;

import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "map")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class Map extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "title", nullable = false, length = 100)
    private String title;

    @Column(name = "description", nullable = false, length = 500)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "group_category")
    private GroupCategory group_category;

    @Enumerated(EnumType.STRING)
    @Column(name = "location_category")
    private PlaceCategory location_category;

    @Enumerated(EnumType.STRING)
    @Column(name = "default_authority", nullable = false)
    private MapAuthority default_authority;

    // 지도 대표 사진 주소 (#197). 없으면 null. 기존 행에 영향이 없도록 null 허용 칸으로 추가한다.
    // 길이는 대표 실행용 SQL(VARCHAR(255) NULL)과 같아야 ddl-auto: update가 칸을 다시 바꾸지 않는다.
    @Column(name = "thumbnail_url", length = 255)
    private String thumbnailUrl;

    // 다른 사람이 찾을 수 있게 할지 (#221). 켠 지도만 남의 지도 목록·소유자 찾기에 나오고 새 참여 요청을 받는다.
    // 처음 값은 꺼짐. NOT NULL + DB 기본값 false: ddl-auto: update가 칸을 더할 때 기존 지도는 false로 채워지고,
    // PR을 되돌려 옛 코드가 이 칸 없이 INSERT해도 지도 만들기가 실패하지 않는다.
    @Column(name = "discoverable", nullable = false)
    @ColumnDefault("false")
    @Builder.Default
    private boolean discoverable = false;

    @OneToMany(mappedBy = "map", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<MapParticipation> participations = new ArrayList<>();

    @OneToMany(mappedBy = "map", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<MapInvitation> invitations = new ArrayList<>();

    @OneToMany(mappedBy = "map", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<Marker> markers = new ArrayList<>();

    // 마커 추가
    public void addMarker(Marker marker) {
        markers.add(marker);
        marker.setMap(this);
    }

    // 마커 삭제
    public void removeMarker(Marker marker) {
        markers.remove(marker);
        marker.setMap(null);
    }

    public void setTitle(String title) { this.title = title; }

    public void setDescription(String description) {
        this.description = description;
    }

    public void updateThumbnailUrl(String thumbnailUrl) {
        this.thumbnailUrl = thumbnailUrl;
    }

    public void updateDiscoverable(boolean discoverable) {
        this.discoverable = discoverable;
    }
}