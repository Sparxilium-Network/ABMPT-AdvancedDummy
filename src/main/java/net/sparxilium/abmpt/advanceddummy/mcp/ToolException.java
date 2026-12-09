// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.mcp;

/** 預期中的工具錯誤（參數錯誤、未連線等），訊息會原樣回給 AI。 */
public class ToolException extends Exception {
    public ToolException(String message) {
        super(message);
    }
}
