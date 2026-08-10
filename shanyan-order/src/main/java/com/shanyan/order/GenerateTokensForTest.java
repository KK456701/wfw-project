package com.shanyan.order;

import com.shanyan.common.utils.JwtUtil;

import java.io.BufferedWriter;
import java.io.FileWriter;
import java.io.IOException;

public class GenerateTokensForTest {
    public static void main(String[] args) {
        String filePath = "tokens.txt";
        try (BufferedWriter writer = new BufferedWriter(new FileWriter(filePath))) {
            for (long i = 1; i <= 1000; i++) {
                String token = JwtUtil.createToken(i);
                writer.write(token);
                writer.newLine();
            }
            System.out.println("成功生成 1000 个测试 token 到文件：" + filePath);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}
