package com.bjfu.lincao.res.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.bjfu.lincao.common.PageResult;
import com.bjfu.lincao.res.dto.ResRequestDtos;
import com.bjfu.lincao.res.service.ResRequestService;

/**
 * 资源变更申请与审批（P1 完整审批链）。
 * 提交只写申请；通过才更新台账与流水；提交人不能自审。
 */
@RestController
@RequestMapping("/api/v1/res/change-requests")
public class ResChangeRequestController {

    private final ResRequestService service;

    public ResChangeRequestController(ResRequestService service) {
        this.service = service;
    }

    /** 提交申请：首次 201，同 Idempotency-Key 重放 200。 */
    @PostMapping
    public ResponseEntity<ResRequestDtos.Detail> submit(
            @RequestBody ResRequestDtos.CreateRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        ResRequestService.SubmitResult result = service.submit(request, key);
        HttpStatus status = result.created() ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status).body(result.detail());
    }

    /** 列表：view=MINE 本人申请；INBOX 组织子树内待审核（缺省）。 */
    @GetMapping
    public PageResult<ResRequestDtos.Summary> list(
            @RequestParam(defaultValue = "MINE") String view,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return service.list(view, status, page, size);
    }

    @GetMapping("/{requestId}")
    public ResRequestDtos.Detail detail(@PathVariable String requestId) {
        return service.detail(requestId);
    }

    /** 审核：decision=APPROVE|REJECT；退回必须有原因；version 乐观并发。 */
    @PostMapping("/{requestId}/review")
    public ResRequestDtos.Detail review(@PathVariable String requestId,
                                        @RequestBody ResRequestDtos.ReviewRequest request,
                                        @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return service.review(requestId, request);
    }
}
