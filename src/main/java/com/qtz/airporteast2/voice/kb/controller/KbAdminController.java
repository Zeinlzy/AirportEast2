package com.qtz.airporteast2.voice.kb.controller;

import com.qtz.airporteast2.voice.kb.service.KbIngestionService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

@RestController
@RequestMapping("/api/kb")
@ConditionalOnProperty(name = "voice.rag.mode", havingValue = "vector")
public class KbAdminController {

    private final KbIngestionService ingestionService;

    public KbAdminController(KbIngestionService ingestionService) {
        this.ingestionService = ingestionService;
    }

    @GetMapping("/status")
    public Mono<KbIngestionService.KbStatus> status() {
        return Mono.fromCallable(ingestionService::status)
                .subscribeOn(Schedulers.boundedElastic());
    }

    @PostMapping("/reindex")
    public Mono<KbIngestionService.KbIndexReport> reindex(@RequestParam(value = "force", defaultValue = "false") boolean force) {
        return Mono.fromCallable(() -> ingestionService.reindex(force))
                .subscribeOn(Schedulers.boundedElastic());
    }
}

