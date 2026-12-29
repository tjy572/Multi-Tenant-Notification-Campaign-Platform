package com.example.demo.worker;

import com.example.demo.repository.CampaignRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CampaignStatusService {

    private static final Logger log =
            LoggerFactory.getLogger(
                    CampaignStatusService.class);

    private final CampaignRepository campaignRepository;

    public CampaignStatusService(
            CampaignRepository campaignRepository) {

        this.campaignRepository = campaignRepository;
    }

    @Scheduled(fixedDelay = 3000, initialDelay = 5000)
    @Transactional
    public void updateCampaignStatuses() {

        int updated =
                campaignRepository.synchronizeCampaignStatuses();

        if (updated > 0) {

            log.info(
                "Updated {} campaign statuses",
                updated
            );
        }
    }
}
