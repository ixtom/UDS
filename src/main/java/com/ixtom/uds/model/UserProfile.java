package com.ixtom.uds.model;

import java.util.List;

import org.hibernate.annotations.DynamicUpdate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

@Entity
@DynamicUpdate
@Table(name = "UserProfile")
public class UserProfile {

    @Id
    private Long id;

    @Column(unique = true)
    private String username;

    @Column(length = 2000)
    private String bio;

    @Column(length = 2048)
    private String youtubeUrl;

    @Column(length = 2048)
    private String instagramUrl;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "avatar_asset_id")
    private ImageAsset avatar;

    @Column(length = 2048)
    private String uploadedAvatarUrl;

    @OneToMany(mappedBy = "owner")
    private List<Duelist> duelists;

    @OneToOne(fetch = FetchType.LAZY)
    @MapsId
    @JoinColumn(name = "id")
    private UserAuth userAuth;

    public UserProfile() {}

    public UserProfile(Long id, String username) {
        this.id = id;
        this.username = username;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getBio() {
        return bio;
    }

    public void setBio(String bio) {
        this.bio = bio;
    }

    public String getYoutubeUrl() {
        return youtubeUrl;
    }

    public void setYoutubeUrl(String youtubeUrl) {
        this.youtubeUrl = youtubeUrl;
    }

    public String getInstagramUrl() {
        return instagramUrl;
    }

    public void setInstagramUrl(String instagramUrl) {
        this.instagramUrl = instagramUrl;
    }

    public ImageAsset getAvatar() {
        return avatar;
    }

    public void setAvatar(ImageAsset avatar) {
        this.avatar = avatar;
    }

    public void setUploadedAvatarUrl(String url) {
        uploadedAvatarUrl = url;
    }

    public String getAvatarUrl() {
        return avatar == null ? uploadedAvatarUrl : avatar.getUrl();
    }

    public UserAuth getUserAuth() {
        return userAuth;
    }

    public void setUserAuth(UserAuth userAuth) {
        this.userAuth = userAuth;
    }

	public List<Duelist> getDuelists() {
		return duelists;
	}

	public void setDuelists(List<Duelist> duelists) {
		this.duelists = duelists;
	}
}
