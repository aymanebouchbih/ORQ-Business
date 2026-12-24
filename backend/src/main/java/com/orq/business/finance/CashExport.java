package com.orq.business.finance;

import java.util.*;
import java.io.*;
import java.time.LocalDate;
import java.nio.charset.StandardCharsets;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.*;

final class CashExport {
    private static final String[] FIELDS={"booked","label","category","method","name","amount"};
    private static final String[] TITLES={"Date","Libellé","Catégorie","Mode","Compte","Montant MAD"};
    static byte[] csv(List<Map<String,Object>> rows){
        var data=new StringBuilder("\ufeff"+String.join(";",TITLES)+"\r\n");
        for(var r:rows){
            var line=new StringJoiner(";");
            for(String field:FIELDS){
                String v=r.get(field).toString().replaceAll("[\\p{Cntrl}]"," ").strip();
                if(field.equals("amount"))v=v.replace('.',',');
                else if(!v.isEmpty()&&"=+-@".indexOf(v.charAt(0))>=0)v="'"+v;
                line.add("\""+v.replace("\"","\"\"")+"\"");
            }
            data.append(line).append("\r\n");
        }
        return data.toString().getBytes(StandardCharsets.UTF_8);
    }
    static byte[] pdf(List<Map<String,Object>> rows,LocalDate start,LocalDate end)throws IOException{
        try(var doc=new PDDocument();var buffer=new ByteArrayOutputStream()){
            var font=new PDType1Font(Standard14Fonts.FontName.COURIER);
            for(int offset=0;offset<Math.max(1,rows.size());offset+=36){
                var page=new PDPage(new PDRectangle(842,595));
                doc.addPage(page);
                try(var out=new PDPageContentStream(doc,page)){
                    out.beginText();
                    out.setFont(font,14);
                    out.newLineAtOffset(30,552);
                    out.showText("ORQ Business   /   Trésorerie   "+start+" - "+end+"   /   "+doc.getNumberOfPages());
                    out.setFont(font,10);
                    out.setLeading(13);
                    out.newLine();
                    out.newLine();
                    String pattern="%-12.12s %-30.30s %-20.20s %-14.14s %-21.21s %22.22s";
                    out.showText(pattern.formatted((Object[])TITLES));
                    for(var row:rows.subList(offset,Math.min(offset+36,rows.size()))){
                        out.newLine();
                        out.showText(pattern.formatted(Arrays.stream(FIELDS).map(row::get).toArray()).replaceAll("[^ -~À-ÿ]","?"));
                    }
                    out.endText();
                }
            }
            doc.save(buffer);
            return buffer.toByteArray();
        }
    }
}
