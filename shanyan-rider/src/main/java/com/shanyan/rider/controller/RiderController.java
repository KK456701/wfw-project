package com.shanyan.rider.controller;

import com.shanyan.common.result.Result;
import com.shanyan.rider.entity.Rider;
import com.shanyan.rider.service.RiderLocationService;
import com.shanyan.rider.service.RiderService;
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
        
        riderLocationService.uploadLocation(riderId, longitude, latitude);
        return Result.success("GPS坐标上传至地理缓存系统成功");
    }

    /**
     * [规范CRUD接口] 批量获取骑手列表
     */
    @GetMapping("/list")
    public Result<List<Rider>> listRiders() {
        return Result.success(riderService.list());
    }

    /**
     * [规范CRUD接口] 根据骑手 ID 获取详细信息
     */
    @GetMapping("/{id}")
    public Result<Rider> getRiderById(@PathVariable("id") Long id) {
        return Result.success(riderService.getById(id));
    }

    /**
     * [规范CRUD接口] 新增或修改骑手信息
     */
    @PostMapping("/saveOrUpdate")
    public Result<Boolean> saveOrUpdateRider(@RequestBody Rider rider) {
        return Result.success(riderService.saveOrUpdate(rider));
    }

    /**
     * [规范CRUD接口] 根据骑手 ID 删除
     */
    @DeleteMapping("/{id}")
    public Result<Boolean> deleteRiderById(@PathVariable("id") Long id) {
        return Result.success(riderService.removeById(id));
    }
}
