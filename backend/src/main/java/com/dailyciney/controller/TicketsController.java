package com.dailyciney.controller;

import com.dailyciney.dto.TicketDtos.TicketsConfigDto;
import com.dailyciney.dto.TicketDtos.TicketsDto;
import com.dailyciney.service.TicketsService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Shows on sale at the ticket site. */
@RestController
@RequestMapping("/api/tickets")
public class TicketsController {

    private final TicketsService tickets;

    public TicketsController(TicketsService tickets) {
        this.tickets = tickets;
    }

    /** Whether there is a ticket site. Never contacts it. */
    @GetMapping("/config")
    public TicketsConfigDto config() {
        return new TicketsConfigDto(tickets.enabled());
    }

    /** film=true: an older list will do (film pages). */
    @GetMapping
    public TicketsDto list(@RequestParam(defaultValue = "false") boolean film) {
        return tickets.tickets(film);
    }
}
