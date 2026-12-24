package com.orq.business.sales;

import java.io.*;
import java.util.*;
import java.math.BigDecimal;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.*;

final class SalePdf {
    private final PDType1Font normal=new PDType1Font(Standard14Fonts.FontName.HELVETICA);
    private final PDType1Font bold=new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
    private void text(PDPageContentStream out,int x,int y,int size,boolean strong,Object value) throws IOException {
        var font=strong?bold:normal;
        StringBuilder safe=new StringBuilder();
        for(char c:String.valueOf(value).toCharArray()){
            try{font.encode(String.valueOf(c));safe.append(c);}
            catch(IllegalArgumentException e){safe.append('?');}
        }
        out.beginText();
        out.setFont(font,size);
        out.setNonStrokingColor(strong?new java.awt.Color(64,50,170):new java.awt.Color(20,20,43));
        out.newLineAtOffset(x,y);
        out.showText(safe.toString());
        out.endText();
    }
    static byte[] render(Map<String,Object> s,List<Map<String,Object>> lines) throws IOException {
        return new SalePdf().write(s,lines);
    }
    private byte[] write(Map<String,Object> s,List<Map<String,Object>> lines) throws IOException {
        try(var doc=new PDDocument(); var buffer=new ByteArrayOutputStream()){
            for(int first=0;first<lines.size();first+=16){
                var page=new PDPage(PDRectangle.A4);
                doc.addPage(page);
                try(var out=new PDPageContentStream(doc,page)){
                    text(out,38,787,21,true,(s.get("kind").equals("DEV")?"Devis ":"Facture ")+s.get("kind")+"-"+s.get("serial"));
                    text(out,38,752,11,false,s.get("issuer"));
                    text(out,38,722,11,true,"Client");
                    text(out,38,703,10,false,s.get("customer_name"));
                    text(out,38,672,10,false,"Date : "+s.get("created_at").toString().substring(0,10)+"      Échéance : "+s.get("due"));
                    int[] xs={38,207,260,353,399,447};
                    String[] titles={"Désignation","Quantité","Prix HT","Remise","TVA","TTC (MAD)"};
                    for(int j=0;j<6;j++)text(out,xs[j],635,9,true,titles[j]);
                    int y=611;
                    for(var l:lines.subList(first,Math.min(lines.size(),first+16))){
                        String name=l.get("name").toString();
                        Object[] values={name.length()>31?name.substring(0,30)+"…":name,l.get("quantity"),l.get("price"),l.get("discount")+"%",l.get("tax")+"%",l.get("total")};
                        for(int j=0;j<6;j++)text(out,xs[j],y,8,false,values[j]);
                        y-=22;
                    }
                    if(first+16>=lines.size()){
                        text(out,315,250,11,false,"Total HT         "+s.get("net")+" MAD");
                        text(out,315,229,11,false,"TVA                "+((BigDecimal)s.get("total")).subtract((BigDecimal)s.get("net"))+" MAD");
                        text(out,315,204,13,true,"Total TTC   "+s.get("total")+" MAD");
                        String terms=Objects.toString(s.get("terms"),"");
                        for(int p=0;p<terms.length();p+=84)text(out,38,161-p/84*15,9,false,terms.substring(p,Math.min(p+84,terms.length())));
                    }
                    text(out,38,36,9,true,"ORQ Business   /   "+doc.getNumberOfPages());
                }
            }
            doc.save(buffer);
            return buffer.toByteArray();
        }
    }
}
