package com.opticsappbg.opticsapp.web;

import com.opticsappbg.opticsapp.stocktake.model.Stocktake;
import com.opticsappbg.opticsapp.stocktake.service.StocktakeService;
import com.opticsappbg.opticsapp.user.model.User;
import com.opticsappbg.opticsapp.user.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Controller
@RequestMapping("/stocktakes")
@RequiredArgsConstructor
public class StocktakeController {

    private final StocktakeService stocktakeService;
    private final UserService userService;

    @PostMapping
    public String createStocktake(
            @RequestParam("productIds") List<Long> productIds,
            Authentication authentication) {

        User currentUser = userService.getCurrentUser(authentication);

        Stocktake stocktake = stocktakeService.createStocktake(
                productIds,
                currentUser
        );

        return "redirect:/stocktakes/" + stocktake.getId();
    }
}