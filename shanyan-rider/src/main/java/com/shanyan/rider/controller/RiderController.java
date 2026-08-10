package com.shanyan.rider.controller;

import com.shanyan.common.result.Result;
import com.shanyan.rider.entity.Rider;
import com.shanyan.rider.service.RiderLocationService;
import com.shanyan.rider.service.RiderService;
import com.shanyan.common.context.UserContextHolder;
import com.shanyan.common.exception.ForbiddenException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/rider/api")
public class RiderController {

    @Autowired
    private RiderLocationService riderLocationService;

    @Autowired
    private RiderService riderService;

    /**
     * 骑手端APP每3秒上传一次 GPS 的接口 (这个高频接口由 Redis GEO 高速缓存承载)
     */
    @PostMapping("/uploadLocation")
    public Result<String> uploadLocation(@RequestParam("riderId") Long riderId, 
                                         @RequestParam("longitude") double longitude, 
                                         @RequestParam("latitude") double latitude) {
        
        if (!UserContextHolder.isAdmin()
                && (!("RIDER".equals(UserContextHolder.getRole()))
                || !riderId.equals(UserContextHolder.getUserId()))) {
            throw new ForbiddenException("只能上报当前骑手自己的位置");
        }
        riderLocationService.uploadLocation(riderId, longitude, latitude);
        return Result.success("GPS坐标上传至地理缓存系统成功");
    }

    @GetMapping("/nearby")
    public Result<List<String>> nearbyRiders(@RequestParam("longitude") double longitude,
                                              @RequestParam("latitude") double latitude,
                                              @RequestParam(value = "distanceKm", defaultValue = "3") double distanceKm) {
        if (longitude < -180 || longitude > 180 || latitude < -90 || latitude > 90) {
            throw new IllegalArgumentException("经纬度超出合法范围");
        }
        if (distanceKm <= 0 || distanceKm > 50) {
            throw new IllegalArgumentException("搜索半径必须大于 0 且不超过 50 公里");
        }
        return Result.success(riderLocationService.getNearbyRiders(longitude, latitude, distanceKm));
    }

    /**
     * [规范CRUD接口] 批量获取骑手列表
     */
    @GetMapping("/list")
    public Result<List<Rider>> listRiders() {
        requireAdmin();
        return Result.success(riderService.list());
    }

    /**
     * [规范CRUD接口] 根据骑手 ID 获取详细信息
     */
    @GetMapping("/{id}")
    public Result<Rider> getRiderById(@PathVariable("id") Long id) {
        requireAdminOrSelf(id);
        return Result.success(riderService.getById(id));
    }

    /**
     * [规范CRUD接口] 新增或修改骑手信息
     */
    @PostMapping("/saveOrUpdate")
    public Result<Boolean> saveOrUpdateRider(@RequestBody Rider rider) {
        requireAdmin();
        return Result.success(riderService.saveOrUpdate(rider));
    }

    /**
     * [规范CRUD接口] 根据骑手 ID 删除
     */
    @DeleteMapping("/{id}")
    public Result<Boolean> deleteRiderById(@PathVariable("id") Long id) {
        requireAdmin();
        return Result.success(riderService.removeById(id));
    }

    private void requireAdmin() {
        if (!UserContextHolder.isAdmin()) {
            throw new ForbiddenException("该操作仅限管理员");
        }
    }

    private void requireAdminOrSelf(Long riderId) {
        if (!UserContextHolder.isAdmin() && !riderId.equals(UserContextHolder.getUserId())) {
            throw new ForbiddenException("无权查看其他骑手信息");
        }
    }
}
