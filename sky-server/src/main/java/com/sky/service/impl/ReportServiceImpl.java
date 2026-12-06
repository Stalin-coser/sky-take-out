package com.sky.service.impl;

import com.sky.dto.GoodsSalesDTO;
import com.sky.entity.Orders;
import com.sky.mapper.OrderMapper;
import com.sky.mapper.UserMapper;
import com.sky.service.ReportService;
import com.sky.service.WorkspaceService;
import com.sky.vo.*;
import org.apache.commons.lang.StringUtils;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Service;

import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class ReportServiceImpl implements ReportService {
    @Autowired
    private OrderMapper orderMapper;
    @Autowired
    private UserMapper userMapper;

    @Autowired
    private WorkspaceService workspaceService;

    @Override
    public TurnoverReportVO getTurnoverStatistics(LocalDate begin, LocalDate end) {

        //当前集合用于存放从begin 到 end 范围内的每天日期
        List<LocalDate> dateList = new ArrayList<>();

        dateList.add(begin);

        while(!begin.equals(end)){
            begin = begin.plusDays(1);
            dateList.add(begin);
        }

        //存放每天的营业额
        List<Double> turnoverList = new ArrayList<>();

        for (LocalDate date : dateList) {

            LocalDateTime beginTime = LocalDateTime.of(date , LocalTime.MIN);
            LocalDateTime endTime = LocalDateTime.of(date , LocalTime.MAX);

            Map map = new HashMap();
            map.put("begin" , beginTime);
            map.put("end" , endTime);
            map.put("status" , Orders.COMPLETED);

            Double turnover = orderMapper.sumByMapper(map);
            if(turnover == null) turnover = 0.0;
            turnoverList.add(turnover);
        }
        return TurnoverReportVO
                .builder()
                .dateList(StringUtils.join(dateList , ","))
                .turnoverList(StringUtils.join(turnoverList , ","))
                .build() ;
    }

    @Override
    public UserReportVO getUserStatistics(LocalDate begin, LocalDate end) {
        //存放在begin和end间的日期
        List<LocalDate> dateList = new ArrayList<>();

        dateList.add(begin);

        while(!begin.equals(end)){
            begin = begin.plusDays(1);
            dateList.add(begin);
        }

        //存放每天的新增用户数量
        List<Integer> newUserList = new ArrayList<>();
        //存放每天的总用户数量
        List<Integer> totalUserList = new ArrayList<>();

        for (LocalDate date : dateList) {
            LocalDateTime beginTime = LocalDateTime.of(date , LocalTime.MIN);
            LocalDateTime endTime = LocalDateTime.of(date , LocalTime.MAX);

            Map map = new HashMap();
            map.put("end" , endTime);

            //总用户数量
            Integer totalUser = userMapper.countByMap(map);
            map.put("begin" , beginTime);

            //当天新增用户数量
            Integer newUser = userMapper.countByMap(map);

            if(totalUser == null) totalUser = 0;
            if(newUser == null) newUser = 0;

            totalUserList.add(totalUser);
            newUserList.add(newUser);
        }
        return UserReportVO
                .builder()
                .newUserList(StringUtils.join(newUserList , ","))
                .totalUserList(StringUtils.join(totalUserList , ","))
                .dateList(StringUtils.join(dateList , ","))
                .build();
    }

    @Override
    public OrderReportVO getOrderStatistics(LocalDate begin, LocalDate end) {
        List<LocalDate> dateList = new ArrayList<>();

        dateList.add(begin);

        while(!begin.equals(end)){
            begin = begin.plusDays(1);
            dateList.add(begin);
        }

        //存放每天的订单总数
        List<Integer> orderCountList = new ArrayList<>();
        //存放每天的有效订单数
        List<Integer> validOrderCountList = new ArrayList<>();

        for (LocalDate date : dateList) {
            //查询每天的订单总数
            LocalDateTime beginTime = LocalDateTime.of(date , LocalTime.MIN);
            LocalDateTime endTime = LocalDateTime.of(date , LocalTime.MAX);

            Integer orderCount = getOrderCount(beginTime, endTime, null);
            //查询每天的有效订单数
            Integer validOrderCount = getOrderCount(beginTime, endTime, Orders.COMPLETED);

            orderCountList.add(orderCount);
            validOrderCountList.add(validOrderCount);
        }

        //计算时间区域内的订单总数
        Integer totalOrderCount = orderCountList.stream().reduce(Integer::sum).get();
        //计算时间区间内的有效订单数
        Integer validOrderCount = validOrderCountList.stream().reduce(Integer::sum).get();
        //计算订单完成率
        Double orderCompletionRate = 0.0;
        if(totalOrderCount != 0){
            orderCompletionRate = validOrderCount.doubleValue() / totalOrderCount;
        }

        return OrderReportVO.builder()
                .dateList(StringUtils.join(dateList , ","))
                .orderCountList(StringUtils.join(orderCountList , ","))
                .validOrderCountList(StringUtils.join(validOrderCountList , ","))
                .totalOrderCount(totalOrderCount)
                .validOrderCount(validOrderCount)
                .orderCompletionRate(orderCompletionRate)
                .build();
    }

    @Override
    public SalesTop10ReportVO getSalesTop10(LocalDate begin, LocalDate end) {
        LocalDateTime beginTime = LocalDateTime.of(begin , LocalTime.MIN);
        LocalDateTime endTime = LocalDateTime.of(end , LocalTime.MAX);

        List<GoodsSalesDTO> salesTop = orderMapper.getSalesTop(beginTime, endTime);

        List<String> name = salesTop.stream().map(GoodsSalesDTO::getName).collect(Collectors.toList());
        String nameList = StringUtils.join(name , ",");

        List<Integer> number = salesTop.stream().map(GoodsSalesDTO::getNumber).collect(Collectors.toList());
        String numberList = StringUtils.join(number, ",");

        return SalesTop10ReportVO.builder()
                .nameList(nameList)
                .numberList(numberList)
                .build();
    }

    @Override
    public void exportBusinessData(HttpServletResponse response) throws IOException {
        LocalDate dateEnd = LocalDate.now().minusDays(1);
        LocalDate dateBegin = dateEnd.minusDays(29);

        ClassPathResource template = new ClassPathResource("template/运营数据报表模板.xlsx");
        try (InputStream in = template.getInputStream(); XSSFWorkbook excel = new XSSFWorkbook(in)) {
            XSSFSheet sheet = excel.getSheet("Sheet1");
            sheet.getRow(1).getCell(1).setCellValue("时间：" + dateBegin + "至" + dateEnd);

            // 概览数据位于模板第 4、5 行，POI 的行索引从 0 开始。
            BusinessDataVO businessData = workspaceService.getBusinessData(dateBegin.atStartOfDay(), dateEnd.atTime(LocalTime.MAX));
            XSSFRow row = sheet.getRow(3);
            row.getCell(2).setCellValue(businessData.getTurnover());
            row.getCell(4).setCellValue(businessData.getOrderCompletionRate());
            row.getCell(6).setCellValue(businessData.getNewUsers());

            row = sheet.getRow(4);
            row.getCell(2).setCellValue(businessData.getValidOrderCount());\



            row.getCell(4).setCellValue(businessData.getUnitPrice());

            // 填充每天的明细数据。
            for (int i = 0; i < 30; i++) {
                LocalDate date = dateBegin.plusDays(i);
                BusinessDataVO businessDataVO = workspaceService.getBusinessData(date.atStartOfDay(), date.atTime(LocalTime.MAX));
                XSSFRow xssfRow = sheet.getRow(7 + i);
                xssfRow.getCell(1).setCellValue(date.toString());
                xssfRow.getCell(2).setCellValue(businessDataVO.getTurnover());
                xssfRow.getCell(3).setCellValue(businessDataVO.getValidOrderCount());
                xssfRow.getCell(4).setCellValue(businessDataVO.getOrderCompletionRate());
                xssfRow.getCell(5).setCellValue(businessDataVO.getUnitPrice());
                xssfRow.getCell(6).setCellValue(businessDataVO.getNewUsers());
            }
            response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            response.setHeader(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                    .filename("运营数据报表.xlsx", StandardCharsets.UTF_8)
                    .build().toString());
            excel.write(response.getOutputStream());
        }
    }

    private Integer getOrderCount(LocalDateTime begin , LocalDateTime end , Integer status){
        Map map = new HashMap();
        map.put("begin" , begin);
        map.put("end" , end);
        map.put("status" , status);

        return orderMapper.countByMap(map);
    }
}
