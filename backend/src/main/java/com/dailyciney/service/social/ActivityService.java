package com.dailyciney.service.social;

import com.dailyciney.dto.PageResponse;
import com.dailyciney.dto.SocialDtos.ActivityDto;
import com.dailyciney.model.*;
import com.dailyciney.repository.ActivityRepository;
import com.dailyciney.repository.FollowRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

@Service
public class ActivityService {

    private final ActivityRepository activityRepository;
    private final FollowRepository followRepository;
    private final SocialMapper mapper;

    public ActivityService(ActivityRepository activityRepository, FollowRepository followRepository, SocialMapper mapper) {
        this.activityRepository = activityRepository;
        this.followRepository = followRepository;
        this.mapper = mapper;
    }

    /** Records one feed line. Call inside the transaction that made the change. */
    public void record(AppUser user, ActivityType type, Movie movie, LogEntry entry, FilmList list, AppUser target, Integer rating) {
        Activity a = new Activity();
        a.setUser(user);
        a.setType(type);
        a.setMovie(movie);
        a.setEntry(entry);
        a.setList(list);
        a.setTargetUser(target);
        a.setRating(rating);
        activityRepository.save(a);
    }

    /**
     * Feed for a viewer: people they follow plus themselves. Guests, and members who follow nobody yet,
     * see everyone's activity.
     */
    @Transactional(readOnly = true)
    public PageResponse<ActivityDto> feed(AppUser viewer, String scope, int page, int size) {
        PageRequest pr = PageRequest.of(Math.max(0, page), Math.min(Math.max(1, size), 50));
        boolean everyone = "everyone".equalsIgnoreCase(scope) || viewer == null;
        if (!everyone) {
            List<Long> ids = new ArrayList<>(followRepository.findFolloweeIds(viewer.getId()));
            if (!ids.isEmpty() || "following".equalsIgnoreCase(scope)) {
                ids.add(viewer.getId());
                return PageResponse.from(activityRepository.findForUsers(ids, pr).map(mapper::activity));
            }
        }
        return PageResponse.from(activityRepository.findEveryone(pr).map(mapper::activity));
    }

    @Transactional(readOnly = true)
    public PageResponse<ActivityDto> forUser(AppUser user, int page, int size) {
        PageRequest pr = PageRequest.of(Math.max(0, page), Math.min(Math.max(1, size), 50));
        return PageResponse.from(activityRepository.findForUsers(List.of(user.getId()), pr).map(mapper::activity));
    }
}
