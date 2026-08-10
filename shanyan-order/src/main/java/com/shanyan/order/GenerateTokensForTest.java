package com.shanyan.order;

import com.shanyan.common.utils.JwtUtil;

import java.io.IOException;
import java.io.BufferedWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public class GenerateTokensForTest {
    public static void main(String[] args) {
        Path filePath = Path.of("tokens.txt");
        try (BufferedWriter writer = Files.newBufferedWriter(filePath, StandardCharsets.UTF_8)) {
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
