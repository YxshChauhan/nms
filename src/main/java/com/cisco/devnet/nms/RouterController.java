package com.cisco.devnet.nms;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;

@Controller
public class RouterController {

    @Autowired
    private RouterService routerService;

    @GetMapping("/")
    public String index(Model model) {
        return "index";
    }

    @PostMapping("/get-config")
    public String getConfig(Model model) {
        RouterService.ConfigResult result = routerService.fetchConfig();
        model.addAttribute("interfaces", result.interfaces);
        model.addAttribute("isMock", result.isMock);
        model.addAttribute("activeTab", "config");
        return "index";
    }

    @PostMapping("/parse-yang")
    public String parseYang(Model model) {
        String parsedYang = routerService.parseYang();
        model.addAttribute("parsedYang", parsedYang);
        model.addAttribute("activeTab", "yang");
        return "index";
    }
}
