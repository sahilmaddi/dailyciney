package com.dailyciney.service.social;

import com.dailyciney.auth.ApiException;
import com.dailyciney.dto.PageResponse;
import com.dailyciney.dto.SocialDtos.*;
import com.dailyciney.model.*;
import com.dailyciney.repository.*;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Members' custom film lists. */
@Service
public class ListService {

    private static final int MAX_ITEMS = 500;

    private final FilmListRepository listRepository;
    private final ListLikeRepository listLikeRepository;
    private final MovieRepository movieRepository;
    private final ActivityService activityService;
    private final SocialMapper mapper;

    public ListService(FilmListRepository listRepository, ListLikeRepository listLikeRepository,
                       MovieRepository movieRepository, ActivityService activityService, SocialMapper mapper) {
        this.listRepository = listRepository;
        this.listLikeRepository = listLikeRepository;
        this.movieRepository = movieRepository;
        this.activityService = activityService;
        this.mapper = mapper;
    }

    @Transactional
    public ListDetailDto create(AppUser user, ListRequest req) {
        FilmList list = new FilmList();
        list.setUser(user);
        applyMeta(list, req);
        replaceItems(list, req.items());
        listRepository.save(list);
        activityService.record(user, ActivityType.CREATED_LIST, null, null, list, null, null);
        return detail(list, user);
    }

    @Transactional
    public ListDetailDto update(Long listId, AppUser user, ListRequest req) {
        FilmList list = list(listId);
        FilmSocialService.requireOwner(list.getUser(), user);
        applyMeta(list, req);
        if (req.items() != null) replaceItems(list, req.items());
        list.setUpdatedAt(Instant.now());
        return detail(list, user);
    }

    @Transactional
    public void delete(Long listId, AppUser user) {
        FilmList list = list(listId);
        FilmSocialService.requireOwner(list.getUser(), user);
        listRepository.delete(list);
    }

    @Transactional
    public ListDetailDto addFilm(Long listId, AppUser user, Long movieId, String note) {
        FilmList list = list(listId);
        FilmSocialService.requireOwner(list.getUser(), user);
        boolean present = list.getItems().stream().anyMatch(i -> i.getMovie().getId().equals(movieId));
        if (!present) {
            if (list.getItems().size() >= MAX_ITEMS) throw ApiException.badRequest("Lists can hold up to 500 films.");
            Movie movie = movieRepository.findById(movieId).orElseThrow(() -> ApiException.notFound("Film"));
            FilmListItem item = new FilmListItem();
            item.setList(list);
            item.setMovie(movie);
            item.setNote(blankToNull(note));
            item.setPosition(list.getItems().size() + 1);
            list.getItems().add(item);
            list.setUpdatedAt(Instant.now());
        }
        return detail(list, user);
    }

    @Transactional
    public ListDetailDto removeFilm(Long listId, AppUser user, Long movieId) {
        FilmList list = list(listId);
        FilmSocialService.requireOwner(list.getUser(), user);
        list.getItems().removeIf(i -> i.getMovie().getId().equals(movieId));
        renumber(list);
        list.setUpdatedAt(Instant.now());
        return detail(list, user);
    }

    @Transactional
    public ListDetailDto like(Long listId, AppUser user, boolean like) {
        FilmList list = list(listId);
        if (list.getUser().getId().equals(user.getId())) throw ApiException.badRequest("You can't like your own list.");
        var existing = listLikeRepository.findByUserIdAndListId(user.getId(), list.getId());
        if (like && existing.isEmpty()) {
            ListLike l = new ListLike();
            l.setUser(user);
            l.setList(list);
            listLikeRepository.save(l);
            list.setLikeCount(list.getLikeCount() + 1);
            activityService.record(user, ActivityType.LIKED_LIST, null, null, list, list.getUser(), null);
        } else if (!like && existing.isPresent()) {
            listLikeRepository.delete(existing.get());
            list.setLikeCount(Math.max(0, list.getLikeCount() - 1));
        }
        return detail(list, user);
    }

    @Transactional(readOnly = true)
    public ListDetailDto get(Long listId, AppUser viewer) {
        return detail(list(listId), viewer);
    }

    @Transactional(readOnly = true)
    public PageResponse<ListSummaryDto> browse(String sort, int page, int size) {
        Sort order = "popular".equalsIgnoreCase(sort)
                ? Sort.by(Sort.Order.desc("likeCount"), Sort.Order.desc("updatedAt"))
                : Sort.by(Sort.Order.desc("updatedAt"));
        return PageResponse.from(listRepository.findAllWithUser(PageRequest.of(Math.max(0, page), Math.min(Math.max(1, size), 50), order))
                .map(mapper::listSummary));
    }

    @Transactional(readOnly = true)
    public List<ListSummaryDto> byUser(AppUser owner) {
        return listRepository.findByUser(owner.getId()).stream().map(mapper::listSummary).toList();
    }

    @Transactional(readOnly = true)
    public List<ListSummaryDto> containing(Long movieId) {
        return listRepository.findContainingMovie(movieId, PageRequest.of(0, 12)).stream().map(mapper::listSummary).toList();
    }

    private ListDetailDto detail(FilmList list, AppUser viewer) {
        boolean liked = viewer != null && listLikeRepository.findByUserIdAndListId(viewer.getId(), list.getId()).isPresent();
        boolean mine = viewer != null && viewer.getId().equals(list.getUser().getId());
        List<ListItemDto> items = list.getItems().stream()
                .map(i -> new ListItemDto(i.getPosition(), i.getNote(), mapper.movie(i.getMovie())))
                .toList();
        return new ListDetailDto(list.getId(), list.getName(), list.getDescription(), list.isRanked(),
                mapper.user(list.getUser()), list.getLikeCount(), liked, mine, list.getCreatedAt(), list.getUpdatedAt(), items);
    }

    private void applyMeta(FilmList list, ListRequest req) {
        String name = req.name() == null ? "" : req.name().strip();
        if (name.isEmpty()) throw ApiException.badRequest("Give the list a name.");
        list.setName(name);
        list.setDescription(blankToNull(req.description()));
        list.setRanked(Boolean.TRUE.equals(req.ranked()));
    }

    private void replaceItems(FilmList list, List<ListItemInput> inputs) {
        list.getItems().clear();
        if (inputs == null || inputs.isEmpty()) return;
        LinkedHashSet<Long> ids = inputs.stream().map(ListItemInput::movieId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (ids.size() > MAX_ITEMS) throw ApiException.badRequest("Lists can hold up to 500 films.");
        Map<Long, Movie> movies = movieRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(Movie::getId, Function.identity()));
        Map<Long, String> notes = inputs.stream().filter(i -> i.note() != null && !i.note().isBlank())
                .collect(Collectors.toMap(ListItemInput::movieId, i -> i.note().strip(), (a, b) -> a));
        int position = 1;
        for (Long id : ids) {
            Movie m = movies.get(id);
            if (m == null) continue;
            FilmListItem item = new FilmListItem();
            item.setList(list);
            item.setMovie(m);
            item.setPosition(position++);
            item.setNote(notes.get(id));
            list.getItems().add(item);
        }
    }

    private static void renumber(FilmList list) {
        int p = 1;
        for (FilmListItem i : list.getItems()) i.setPosition(p++);
    }

    private FilmList list(Long id) {
        return listRepository.findById(id).orElseThrow(() -> ApiException.notFound("List"));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
