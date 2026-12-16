package com.dailydevinsight.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class LoginController {

    private final boolean demoEnabled;

    public LoginController(@Value("${demo.enabled:false}") boolean demoEnabled) {
        this.demoEnabled = demoEnabled;
    }

    /**
     * @date 2026-04-15
     * @desc 사용자 로그인 페이지를 렌더링합니다.
     */
    @GetMapping("/login")
    public String login(
            @RequestParam(value = "error", required = false) String error,
            @RequestParam(value = "logout", required = false) String logout,
            @RequestParam(value = "withdraw", required = false) String withdraw,
            @RequestParam(value = "demoUnavailable", required = false) String demoUnavailable,
            Model model,
            RedirectAttributes redirectAttributes
    ) {
        if (error != null) {
            redirectAttributes.addFlashAttribute("loginError", true);
            return "redirect:/login";
        }
        if (logout != null) {
            redirectAttributes.addFlashAttribute("logoutSuccess", true);
            return "redirect:/login";
        }
        if (withdraw != null) {
            redirectAttributes.addFlashAttribute("withdrawSuccess", true);
            return "redirect:/login";
        }
        if (demoUnavailable != null) {
            redirectAttributes.addFlashAttribute("demoUnavailable", true);
            return "redirect:/login";
        }
        model.addAttribute("demoEnabled", demoEnabled);
        return "views/login";
    }

    /**
     * @date 2026-04-15
     * @desc 관리자 로그인 페이지를 렌더링합니다.
     */
    @GetMapping("/admin/login")
    public String adminLogin(
            @RequestParam(value = "error", required = false) String error,
            @RequestParam(value = "logout", required = false) String logout,
            @RequestParam(value = "adminDenied", required = false) String adminDenied,
            @RequestParam(value = "csrfError", required = false) String csrfError,
            Model model,
            RedirectAttributes redirectAttributes
    ) {
        if (error != null) {
            redirectAttributes.addFlashAttribute("adminLoginError", true);
            return "redirect:/admin/login";
        }
        if (logout != null) {
            redirectAttributes.addFlashAttribute("adminLogoutSuccess", true);
            return "redirect:/admin/login";
        }
        if (adminDenied != null) {
            redirectAttributes.addFlashAttribute("adminDeniedError", true);
            return "redirect:/admin/login";
        }
        if (csrfError != null) {
            redirectAttributes.addFlashAttribute("adminCsrfError", true);
            return "redirect:/admin/login";
        }
        model.addAttribute("demoEnabled", demoEnabled);
        return "views/admin-login";
    }
}
