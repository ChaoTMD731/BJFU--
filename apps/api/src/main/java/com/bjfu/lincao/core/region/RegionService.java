package com.bjfu.lincao.core.region;

import java.util.List;

import org.springframework.stereotype.Service;

import com.bjfu.lincao.common.PageResult;
import com.bjfu.lincao.core.region.mapper.RegionMapper;

@Service
public class RegionService {

    private static final int MAX_SIZE = 100;

    private final RegionMapper regionMapper;

    public RegionService(RegionMapper regionMapper) {
        this.regionMapper = regionMapper;
    }

    public PageResult<Region> list(String regionType, String keyword, int page, int size) {
        if (page < 1) {
            throw new IllegalArgumentException("page 必须 >= 1");
        }
        if (size < 1 || size > MAX_SIZE) {
            throw new IllegalArgumentException("size 必须在 1.." + MAX_SIZE + " 之间");
        }
        if (regionType != null && !regionType.isBlank()
                && !"FOREST".equals(regionType) && !"GRASS".equals(regionType)) {
            throw new IllegalArgumentException("regionType 只允许 FOREST 或 GRASS");
        }
        int offset = (page - 1) * size;
        List<Region> items = regionMapper.findPage(regionType, keyword, size, offset);
        long total = regionMapper.count(regionType, keyword);
        return PageResult.of(items, total, page, size);
    }
}
