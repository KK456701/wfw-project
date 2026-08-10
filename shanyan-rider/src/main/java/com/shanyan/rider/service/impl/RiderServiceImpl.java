package com.shanyan.rider.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.shanyan.rider.entity.Rider;
import com.shanyan.rider.mapper.RiderMapper;
import com.shanyan.rider.service.RiderService;
import org.springframework.stereotype.Service;

@Service
public class RiderServiceImpl extends ServiceImpl<RiderMapper, Rider> implements RiderService {
}
